package dev.koshkavach.app

import com.sun.net.httpserver.HttpServer
import dev.koshkavach.app.aws.DynamoBudgets
import dev.koshkavach.app.aws.DynamoTable
import java.net.InetSocketAddress
import java.net.URI
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.core.exception.SdkException
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.dynamodb.DynamoDbClient

class AwsFailureTest {
    // traces: REQ-AWS-001 REQ-AWS-002
    @Test
    fun unavailableDatabaseFailsInsteadOfReturningAnEmptyOrMemoryStore() {
        val calls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            calls.incrementAndGet()
            val body = """{"__type":"ServiceUnavailable","message":"isolated test outage"}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/x-amz-json-1.0")
            exchange.sendResponseHeaders(503, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            DynamoDbClient.builder().endpointOverride(URI("http://127.0.0.1:${server.address.port}"))
                .region(Region.US_EAST_1).credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .overrideConfiguration { it.apiCallTimeout(Duration.ofSeconds(2)).apiCallAttemptTimeout(Duration.ofMillis(500)) }
                .build().use { client ->
                    assertFailsWith<SdkException> { DynamoBudgets(DynamoTable(client, "test-state")).all() }
                }
            assertTrue(calls.get() > 0)
        } finally {
            server.stop(0)
        }
    }
}
