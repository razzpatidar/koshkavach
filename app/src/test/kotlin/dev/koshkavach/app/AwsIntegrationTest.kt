package dev.koshkavach.app

import dev.koshkavach.app.aws.*
import dev.koshkavach.core.engine.CostWatchEngine
import dev.koshkavach.core.ledger.Ledger
import dev.koshkavach.core.model.*
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import java.time.YearMonth
import java.util.Optional
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.*
import org.junit.jupiter.api.*
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.cloudformation.CloudFormationClient
import software.amazon.awssdk.services.cloudformation.model.Parameter
import software.amazon.awssdk.services.dynamodb.DynamoDbClient
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.ObjectIdentifier
import software.amazon.awssdk.services.sns.SnsClient
import software.amazon.awssdk.services.sqs.SqsClient
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Dedicated :app:localstackTest target; emulator failures fail the task rather than skipping it. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AwsIntegrationTest {
    private val endpoint = URI(System.getProperty("kavach.test.endpoint", "http://127.0.0.1:4566"))
    private val prefix = "kt-" + UUID.randomUUID().toString().replace("-", "").take(12)
    private val tableName = "$prefix-state"
    private val bucket = "$prefix-usage-000000000000-us-east-1"
    private val topic = "arn:aws:sns:us-east-1:000000000000:$prefix-alerts"
    private val credentials = StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"))
    private val region = Region.US_EAST_1
    private val override = ClientOverrideConfiguration.builder().apiCallTimeout(Duration.ofSeconds(15)).build()
    private val cloud = CloudFormationClient.builder().endpointOverride(endpoint).region(region).credentialsProvider(credentials)
        .httpClientBuilder(UrlConnectionHttpClient.builder()).overrideConfiguration(override).build()
    private val dynamo = DynamoDbClient.builder().endpointOverride(endpoint).region(region).credentialsProvider(credentials)
        .httpClientBuilder(UrlConnectionHttpClient.builder()).overrideConfiguration(override).build()
    private val s3 = S3Client.builder().endpointOverride(endpoint).region(region).credentialsProvider(credentials).forcePathStyle(true)
        .httpClientBuilder(UrlConnectionHttpClient.builder()).overrideConfiguration(override).build()
    private val sns = SnsClient.builder().endpointOverride(endpoint).region(region).credentialsProvider(credentials)
        .httpClientBuilder(UrlConnectionHttpClient.builder()).overrideConfiguration(override).build()
    private val sqs = SqsClient.builder().endpointOverride(endpoint).region(region).credentialsProvider(credentials)
        .httpClientBuilder(UrlConnectionHttpClient.builder()).overrideConfiguration(override).build()
    private val table = DynamoTable(dynamo, tableName, pageSize = 2)
    private val project = ProjectId("integration")
    private val month = YearMonth.of(2026, 12)
    private val root = Path.of(System.getProperty("kavach.project.root"))
    private var provisioned = false

    @BeforeAll
    fun provision() {
        println("Isolated LocalStack fixture: $prefix at $endpoint")
        cloud.createStack { it.stackName(prefix).templateBody(Files.readString(root.resolve("infra/aws/resources.yaml")))
            .parameters(Parameter.builder().parameterKey("ResourcePrefix").parameterValue(prefix).build())
            .capabilitiesWithStrings("CAPABILITY_IAM") }
        waitUntil("CloudFormation create") {
            val status = cloud.describeStacks { it.stackName(prefix) }.stacks().single().stackStatusAsString()
            check(!status.contains("FAILED") && !status.contains("ROLLBACK")) { "LocalStack stack failed: $status" }
            status == "CREATE_COMPLETE"
        }
        provisioned = true
    }

    @BeforeEach
    fun clearOwnState() {
        for (partition in listOf("BUDGET", "ALERT", "ALERTKEY", "DLQ", "AUDIT")) table.clear(partition)
    }

    @AfterAll
    fun cleanUp() {
        try {
            if (provisioned) {
                cloud.deleteStack { it.stackName(prefix) }
                waitUntil("CloudFormation delete") {
                    cloud.listStacks().stackSummaries().any { it.stackName() == prefix && it.stackStatusAsString() == "DELETE_COMPLETE" }
                }
                // The infrastructure intentionally retains data; only this suite's random fixtures are removed.
                val versions = s3.listObjectVersionsPaginator { it.bucket(bucket) }.asSequence()
                    .flatMap { page -> (page.versions().map { it.key() to it.versionId() } +
                        page.deleteMarkers().map { it.key() to it.versionId() }).asSequence() }.toList()
                for (chunk in versions.chunked(1000)) {
                    s3.deleteObjects { it.bucket(bucket).delete { delete -> delete.objects(chunk.map { (key, version) ->
                        ObjectIdentifier.builder().key(key).versionId(version).build() }) } }
                }
                s3.deleteBucket { it.bucket(bucket) }
                dynamo.deleteTable { it.tableName(tableName) }
            }
        } finally {
            listOf(cloud, dynamo, s3, sns, sqs).forEach { it.close() }
        }
    }

    // traces: REQ-AWS-002 OPS-AWS-001
    @Test
    fun durableStoresPreservePrecisionPaginationAndAuditSequence() {
        val budgets = DynamoBudgets(table)
        repeat(7) { budgets.save(Budget(ProjectId("p$it"), Usd(1_000_000_001L + it))) }
        assertEquals(7, DynamoBudgets(table).all().size)
        assertEquals(Usd(1_000_000_004L), budgets.find(ProjectId("p3"))?.monthlyLimit)
        assertTrue(budgets.delete(ProjectId("p3")))
        assertFalse(budgets.delete(ProjectId("p3")))
        val audit = DynamoAudit(table)
        val ids = (1..7).map { audit.record("TEST", "fixture", "entry$it").id }
        assertEquals(ids.reversed().take(3), DynamoAudit(table).recent(3).map { it.id })
        audit.clear()
        assertTrue(audit.recent(5).isEmpty())
        assertTrue(audit.record("NEXT", "fixture", "after clear").id > ids.last())
    }

    // traces: REQ-AWS-002
    @Test
    fun conditionalAlertsAndAtomicDlqAttemptsSurviveConcurrentWriters() {
        val alert = alert()
        val alerts = DynamoAlerts(table)
        Executors.newFixedThreadPool(4).use { executor ->
            val recorded = (1..12).map { executor.submit<Boolean> { alerts.tryRecord(alert) } }
            assertEquals(1, recorded.count { it.get(15, TimeUnit.SECONDS) })
            val dlq = DynamoDeadLetters(table)
            val attempts = (1..12).map { executor.submit<Int> { dlq.enqueue(alert, "outage").attempts } }
            assertEquals((1..12).toList(), attempts.map { it.get(15, TimeUnit.SECONDS) }.sorted())
        }
        assertTrue(DynamoAlerts(table).contains(alert.key))
        assertEquals(1, alerts.recent(20).size)
        assertEquals(12, DynamoDeadLetters(table).all().single().attempts)
        assertTrue(DynamoDeadLetters(table).remove(alert.key))
        assertTrue(DynamoDeadLetters(table).isEmpty())
        repeat(8) { n -> alerts.tryRecord(alert.copy(key = alert.key.copy(project = ProjectId("p$n")))) }
        val expected = (listOf(alert) + (0..7).map { n -> alert.copy(key = alert.key.copy(project = ProjectId("p$n"))) })
            .sortedBy { it.id }.take(3)
        assertEquals(expected, alerts.recent(3))
        alerts.clear()
        assertFalse(alerts.contains(alert.key))
        assertTrue(alerts.recent(1).isEmpty())
    }

    // traces: REQ-AWS-002 REQ-AWS-004
    @Test
    fun longUnicodeProjectNamesCannotOverflowAlertOrDlqKeysAfterPublish() {
        val project = ProjectId("α".repeat(1000))
        val budget = Budget(project, 50.usd)
        DynamoBudgets(table).save(budget)
        assertEquals(budget, DynamoBudgets(table).find(project))
        val alert = alert().copy(key = AlertKey(project, month, Severity.CRITICAL))
        SnsAlertSink(sns, topic).deliver(alert)
        val alerts = DynamoAlerts(table)
        assertTrue(alerts.tryRecord(alert))
        assertTrue(alerts.contains(alert.key))
        assertEquals(alert, alerts.recent(1).single())
        val dlq = DynamoDeadLetters(table)
        assertEquals(alert, dlq.enqueue(alert, "fixture").alert)
        assertTrue(dlq.remove(alert.key))
    }

    // traces: REQ-AWS-004
    @Test
    fun failedSnsDeliveryPersistsAndReplaysToActualSqsSubscription() {
        val budgets = DynamoBudgets(table)
        val alerts = DynamoAlerts(table)
        val dlq = DynamoDeadLetters(table)
        val audit = DynamoAudit(table)
        val failureProject = ProjectId("failure-${UUID.randomUUID()}")
        budgets.save(Budget(failureProject, 50.usd))
        val ledger = Ledger().apply { add(UsageRecord(month.atDay(1), failureProject, ServiceName("s3"), 100.usd)) }
        val failed = CostWatchEngine(budgets, alerts, SnsAlertSink(sns, "$topic-missing"), dlq, audit)
        failed.dispatch(failed.evaluate(ledger.snapshot(), month))
        assertEquals(1, dlq.all().single().attempts)
        assertTrue(alerts.recent(1).isEmpty())
        val recovered = CostWatchEngine(budgets, alerts, SnsAlertSink(sns, topic), dlq, audit)
        assertEquals(1, recovered.replayDeadLetters().replayed)
        assertTrue(dlq.isEmpty())
        val queue = sqs.getQueueUrl { it.queueName("$prefix-notifications") }.queueUrl()
        val messages = sqs.receiveMessage { it.queueUrl(queue).waitTimeSeconds(5).maxNumberOfMessages(10) }.messages()
        assertTrue(messages.any { AlertCodec.decode(it.body()).let { alert -> alert.key.project == failureProject && alert.spend == 100.usd } })
        messages.forEach { message -> sqs.deleteMessage { it.queueUrl(queue).receiptHandle(message.receiptHandle()) } }
        assertEquals(0, recovered.replayDeadLetters().replayed)
        assertEquals(1, DynamoAlerts(table).recent(20).size)
    }

    // traces: REQ-AWS-001 REQ-AWS-003 OPS-AWS-001
    @Test
    fun packagedApplicationUsesS3AndDynamoAndRehydratesOnRestart() {
        val key = "usage/test.csv"
        s3.putObject({ it.bucket(bucket).key(key) }, RequestBody.fromString(
            "ts,project,service,cost_usd\n2026-12-01,integration,s3,40\nbroken\n2026-12-02,integration,ec2,60\n"))
        val backend = AwsBackend(object : BackendConfig {
            override fun mode() = "localstack"
            override fun region() = "us-east-1"
            override fun endpoint() = Optional.of(endpoint)
            override fun table() = Optional.of(tableName)
            override fun bucket() = Optional.of(bucket)
            override fun topicArn() = Optional.of(topic)
        })
        backend.use {
            assertNotNull(it.stores().usage)
            assertEquals("ts,project,service,cost_usd", it.stores().usage?.invoke(key)?.bufferedReader()?.use { reader -> reader.readLine() })
        }
        application { api ->
            assertEquals(401, api("GET", "/api/state", null, null).statusCode())
            assertEquals(403, api("POST", "/api/ingest/s3", """{"key":"$key"}""", VIEWER).statusCode())
            assertEquals(200, api("PUT", "/api/budgets/integration", """{"limit":50}""", ADMIN).statusCode())
            assertEquals(202, api("POST", "/api/ingest/s3", """{"key":"$key","reset":true}""", ADMIN).statusCode())
            waitUntil("S3 ingestion") {
                val ingest = json(api("GET", "/api/ingest/status", null, ADMIN))["ingest"]?.jsonObject
                ingest?.get("label")?.jsonPrimitive?.content == "S3 $key" && ingest["running"]?.jsonPrimitive?.boolean == false
            }
            api("POST", "/api/check", null, ADMIN).also { assertEquals(200, it.statusCode()) }
            val state = json(api("GET", "/api/state", null, ADMIN))
            assertEquals(2L, state.getValue("ledgerRecords").jsonPrimitive.long)
            assertEquals(100.0, state.getValue("totals").jsonObject.getValue("spend").jsonPrimitive.double)
            assertEquals(50.usd, DynamoBudgets(table).find(project)?.monthlyLimit)
            for (invalidKey in listOf("", "k".repeat(1025))) {
                assertEquals(400, api("POST", "/api/ingest/s3", """{"key":"$invalidKey"}""", ADMIN).statusCode())
            }
            assertEquals(202, api("POST", "/api/ingest/s3", """{"key":"missing.csv","reset":true}""", ADMIN).statusCode())
            waitUntil("missing S3 object failure") {
                val ingest = json(api("GET", "/api/ingest/status", null, ADMIN)).getValue("ingest").jsonObject
                ingest["label"]?.jsonPrimitive?.content == "S3 missing.csv" && ingest["error"] != JsonNull
            }
            assertEquals(2L, json(api("GET", "/api/state", null, ADMIN)).getValue("ledgerRecords").jsonPrimitive.long)
        }
        application(key) { api ->
            waitUntil("S3 restart replay") {
                val state = json(api("GET", "/api/state", null, ADMIN))
                state.getValue("ledgerRecords").jsonPrimitive.long == 2L &&
                    state.getValue("totals").jsonObject.getValue("spend").jsonPrimitive.double == 100.0
            }
            assertEquals(100.0, json(api("GET", "/api/state", null, ADMIN)).getValue("totals").jsonObject.getValue("spend").jsonPrimitive.double)
        }
    }

    private fun alert() = Alert(AlertKey(project, month, Severity.CRITICAL), "fixture", 100.usd, 50.usd,
        Instant.parse("2026-12-01T00:00:00.123456789Z"))
    private fun json(response: HttpResponse<String>): JsonObject {
        assertEquals(200, response.statusCode(), response.body())
        return Json.parseToJsonElement(response.body()).jsonObject
    }

    private fun waitUntil(label: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90)
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out: $label" }
            Thread.sleep(100)
        }
    }

    private fun application(startupKey: String? = null,
        block: ((String, String, String?, String?) -> HttpResponse<String>) -> Unit) {
        val port = ServerSocket(0).use { it.localPort }
        val log = root.resolve("app/build/localstack-test/$prefix-${UUID.randomUUID()}.log")
        Files.createDirectories(log.parent)
        val builder = ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(), "-jar",
            root.resolve("app/build/quarkus-app/quarkus-run.jar").toString()).redirectErrorStream(true).redirectOutput(log.toFile())
        builder.environment().apply {
            put("QUARKUS_PROFILE", "localstack"); put("KAVACH_HOST", "127.0.0.1"); put("KAVACH_PORT", port.toString())
            put("KAVACH_AWS_ENDPOINT", endpoint.toString()); put("KAVACH_STATE_TABLE", tableName)
            put("KAVACH_USAGE_BUCKET", bucket); put("KAVACH_ALERT_TOPIC_ARN", topic); put("AWS_REGION", "us-east-1")
            put("KAVACH_ADMIN_TOKEN", ADMIN); put("KAVACH_VIEWER_TOKEN", VIEWER); put("KAVACH_DEMO_AUTH", "false")
            put("KAVACH_AUTO_DEMO", "false"); put("KAVACH_CHECK_EVERY_SECONDS", "3600")
            remove("KAVACH_USAGE_FILE"); remove("KAVACH_USAGE_S3_KEY")
            startupKey?.let { put("KAVACH_USAGE_S3_KEY", it) }
        }
        val process = builder.start()
        try {
            val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()
            val api = { method: String, path: String, body: String?, token: String? ->
                val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).timeout(Duration.ofSeconds(20))
                    .method(method, body?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody())
                if (body != null) request.header("Content-Type", "application/json")
                if (token != null) request.header("Authorization", "Bearer $token")
                client.send(request.build(), HttpResponse.BodyHandlers.ofString())
            }
            waitUntil("application startup; inspect $log") {
                check(process.isAlive) { "Application exited; inspect $log" }
                try { api("GET", "/api/health", null, null).statusCode() == 200 } catch (_: java.io.IOException) { false }
            }
            block(api)
        } finally {
            process.destroy()
            if (!process.waitFor(5, TimeUnit.SECONDS)) { process.destroyForcibly(); process.waitFor() }
        }
    }

    companion object {
        private const val ADMIN = "integration-admin-token-00000000000000000000"
        private const val VIEWER = "integration-viewer-token-0000000000000000000"
    }
}
