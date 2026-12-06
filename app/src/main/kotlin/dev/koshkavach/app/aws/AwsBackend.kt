package dev.koshkavach.app.aws

import dev.koshkavach.core.memory.*
import dev.koshkavach.core.port.*
import jakarta.annotation.PreDestroy
import jakarta.enterprise.inject.Produces
import jakarta.inject.Singleton
import org.eclipse.microprofile.config.inject.ConfigProperty
import java.io.InputStream
import java.net.URI
import java.time.Duration
import java.util.Optional
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration
import software.amazon.awssdk.core.SdkSystemSetting
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.dynamodb.DynamoDbClient
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.sns.SnsClient

interface BackendConfig {
    fun mode(): String
    fun region(): String
    fun endpoint(): Optional<URI>
    fun table(): Optional<String>
    fun bucket(): Optional<String>
    fun topicArn(): Optional<String>
}

@Singleton
class BackendConfigValues(
    @ConfigProperty(name = "kavach.backend.mode", defaultValue = "memory") private val modeValue: String,
    @ConfigProperty(name = "kavach.backend.region", defaultValue = "us-east-1") private val regionValue: String,
    @ConfigProperty(name = "kavach.backend.endpoint") private val endpointValue: Optional<URI>,
    @ConfigProperty(name = "kavach.backend.table") private val tableValue: Optional<String>,
    @ConfigProperty(name = "kavach.backend.bucket") private val bucketValue: Optional<String>,
    @ConfigProperty(name = "kavach.backend.topic-arn") private val topicValue: Optional<String>
) : BackendConfig {
    override fun mode() = modeValue
    override fun region() = regionValue
    override fun endpoint() = endpointValue
    override fun table() = tableValue
    override fun bucket() = bucketValue
    override fun topicArn() = topicValue
}

data class AwsSettings(
    val mode: String,
    val region: String = "us-east-1",
    val endpoint: URI? = null,
    val table: String? = null,
    val bucket: String? = null,
    val topicArn: String? = null
) {
    init {
        require(mode in setOf("memory", "localstack", "aws")) { "backend mode must be memory, localstack or aws" }
        if (mode != "memory") {
            require(region.isNotBlank() && !table.isNullOrBlank() && !bucket.isNullOrBlank() && !topicArn.isNullOrBlank()) {
                "Cloud backend requires region, table, bucket and topic ARN"
            }
        }
        if (mode == "localstack") {
            require(endpoint != null && endpoint.scheme in setOf("http", "https") && endpoint.host != null &&
                endpoint.userInfo == null && endpoint.query == null && endpoint.fragment == null &&
                endpoint.path in setOf("", "/") && !endpoint.host.endsWith("amazonaws.com") && !endpoint.host.endsWith("amazonaws.com.cn")) {
                "LocalStack requires an explicit emulator HTTP(S) endpoint"
            }
        } else {
            require(endpoint == null) { "Endpoint overrides are allowed only in localstack mode" }
        }
    }
}

data class BackendStores(
    val budgets: BudgetRepository,
    val alerts: AlertStore,
    val dlq: DeadLetterStore,
    val audit: AuditStore,
    val sink: AlertSink,
    val usage: ((String) -> InputStream)? = null
) {
    companion object {
        fun memory() = BackendStores(InMemoryBudgetRepository(), InMemoryAlertStore(),
            InMemoryDeadLetterStore(), InMemoryAuditStore(), AlertSink {})
    }
}

/** No provisioning and no requests to AWS occur in memory mode. */
@Singleton
class AwsBackend(config: BackendConfig) : AutoCloseable {
    private val settings = AwsSettings(config.mode(), config.region(), config.endpoint().orElse(null),
        config.table().orElse(null), config.bucket().orElse(null), config.topicArn().orElse(null))
    private val resources = mutableListOf<AutoCloseable>()
    private val stores = if (settings.mode == "memory") BackendStores.memory() else createStores()

    private fun createStores(): BackendStores {
        if (settings.mode == "aws") verifyAwsEndpointIsolation()
        val credentials = if (settings.mode == "localstack") {
            StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"))
        } else {
            DefaultCredentialsProvider.builder().build().also { resources.add(it) }
        }
        val override = ClientOverrideConfiguration.builder()
            .apiCallTimeout(Duration.ofSeconds(15)).apiCallAttemptTimeout(Duration.ofSeconds(5)).build()
        fun http() = UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(2)).socketTimeout(Duration.ofSeconds(5))
        val region = Region.of(settings.region)
        val dynamo = DynamoDbClient.builder().region(region).credentialsProvider(credentials)
            .httpClientBuilder(http()).overrideConfiguration(override).apply { settings.endpoint?.let { endpointOverride(it) } }
            .build().also { resources.add(it) }
        val s3 = S3Client.builder().region(region).credentialsProvider(credentials)
            .forcePathStyle(settings.mode == "localstack").httpClientBuilder(http()).overrideConfiguration(override)
            .apply { settings.endpoint?.let { endpointOverride(it) } }.build().also { resources.add(it) }
        val sns = SnsClient.builder().region(region).credentialsProvider(credentials)
            .httpClientBuilder(http()).overrideConfiguration(override).apply { settings.endpoint?.let { endpointOverride(it) } }
            .build().also { resources.add(it) }
        val table = DynamoTable(dynamo, requireNotNull(settings.table))
        return BackendStores(DynamoBudgets(table), DynamoAlerts(table), DynamoDeadLetters(table), DynamoAudit(table),
            SnsAlertSink(sns, requireNotNull(settings.topicArn)),
            { key -> s3.getObject { it.bucket(settings.bucket).key(key) } })
    }

    @Produces
    @Singleton
    fun stores(): BackendStores = stores

    @PreDestroy
    override fun close() {
        resources.asReversed().forEach { it.close() }
    }
}

/** Read the same setting used by the SDK, including JVM-property precedence over environment. */
internal fun verifyAwsEndpointIsolation() {
    require(SdkSystemSetting.AWS_IGNORE_CONFIGURED_ENDPOINT_URLS.getBooleanValue().orElse(false)) {
        "AWS mode requires AWS_IGNORE_CONFIGURED_ENDPOINT_URLS=true to ignore emulator/profile endpoint settings"
    }
}
