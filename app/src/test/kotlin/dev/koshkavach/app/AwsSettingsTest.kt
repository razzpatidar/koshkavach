package dev.koshkavach.app

import dev.koshkavach.app.aws.*
import dev.koshkavach.core.model.*
import java.net.URI
import java.time.Instant
import java.time.YearMonth
import kotlin.test.*

class AwsSettingsTest {
    // traces: REQ-AWS-001
    @Test
    fun explicitModesDoNotFallBackOrUseEmulatorSettingsOnAws() {
        AwsSettings("memory")
        AwsSettings("aws", table = "state", bucket = "usage", topicArn = "arn:aws:sns:us-east-1:123456789012:alerts")
        AwsSettings("localstack", endpoint = URI("http://localhost:4566"), table = "state", bucket = "usage", topicArn = "topic")
        assertFailsWith<IllegalArgumentException> { AwsSettings("unknown") }
        assertFailsWith<IllegalArgumentException> { AwsSettings("aws") }
        assertFailsWith<IllegalArgumentException> { AwsSettings("aws", endpoint = URI("http://localhost:4566")) }
        for (endpoint in listOf("https://sns.amazonaws.com", "file:///tmp/socket", "http://user:pass@localhost:4566", "http://localhost:4566/path")) {
            assertFailsWith<IllegalArgumentException> {
                AwsSettings("localstack", endpoint = URI(endpoint), table = "state", bucket = "usage", topicArn = "topic")
            }
        }
    }

    // traces: REQ-AWS-002 REQ-AWS-004
    @Test
    fun persistedAlertContractRoundTripsNanosAndIdentifiers() {
        val alert = Alert(AlertKey(ProjectId("team,α#one"), YearMonth.of(2026, 12), Severity.CRITICAL),
            "quoted \\\"message\\\"", Usd(9_000_000_001L), Usd(8_000_000_003L), Instant.parse("2026-12-01T12:34:56.123456789Z"))
        assertEquals(alert, AlertCodec.decode(AlertCodec.encode(alert)))
        assertFails { AlertCodec.decode("invalid") }
    }
    // traces: REQ-AWS-001
    @Test
    fun awsModeRequiresSdkEndpointOverrideIsolation() {
        val key = "aws.ignoreConfiguredEndpointUrls"
        val previous = System.getProperty(key)
        try {
            System.setProperty(key, "false")
            assertFailsWith<IllegalArgumentException> { verifyAwsEndpointIsolation() }
            System.setProperty(key, "true")
            verifyAwsEndpointIsolation()
        } finally {
            if (previous == null) System.clearProperty(key) else System.setProperty(key, previous)
        }
    }

    // traces: OPS-AWS-001
    @Test
    fun templatePrefixFitsS3BucketBoundsAcrossSdkRegions() {
        val template = java.nio.file.Files.readString(java.nio.file.Path.of("..", "infra", "aws", "resources.yaml"))
        val allowed = Regex(Regex("AllowedPattern: '([^']+)'").find(template)?.groupValues?.get(1) ?: error("Missing prefix constraint"))
        val maximum = (1..100).map { "k".repeat(it) }.filter(allowed::matches).maxBy { it.length }
        assertFalse(allowed.matches("k".repeat(maximum.length + 1)))
        for (region in software.amazon.awssdk.regions.Region.regions()) {
            assertTrue("$maximum-usage-123456789012-${region.id()}".length <= 63, region.id())
        }
    }

    // traces: REQ-AWS-004 DERIVED-AWS-001
    @Test
    fun oversizedTransportPayloadIsRejectedBeforeAnySnsCall() {
        val sns = java.lang.reflect.Proxy.newProxyInstance(
            software.amazon.awssdk.services.sns.SnsClient::class.java.classLoader,
            arrayOf(software.amazon.awssdk.services.sns.SnsClient::class.java)
        ) { _, _, _ -> error("SNS must not be called for an invalid payload") } as software.amazon.awssdk.services.sns.SnsClient
        val alert = Alert(AlertKey(ProjectId("p"), YearMonth.of(2026, 12), Severity.WARN),
            "x".repeat(262_145), 1.usd, 2.usd, Instant.now())
        assertFailsWith<IllegalArgumentException> { SnsAlertSink(sns, "topic").deliver(alert) }
    }

}
