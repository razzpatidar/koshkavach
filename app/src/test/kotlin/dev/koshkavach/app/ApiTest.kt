package dev.koshkavach.app

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.QuarkusTestProfile
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.nio.file.Files

class ApiAuthenticationProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> = mapOf(
        "kavach.admin-token" to "test-only-admin-token-00000000000000000000",
        "kavach.viewer-token" to "test-only-viewer-token-0000000000000000000",
        "kavach.demo-auth" to "false"
    )
}

@QuarkusTest
@TestProfile(ApiAuthenticationProfile::class)
class ApiTest {
    private fun authorized(role: String = "ADMIN") = given().header("Authorization", "Bearer " +
        if (role == "VIEWER") "test-only-viewer-token-0000000000000000000" else "test-only-admin-token-00000000000000000000")

    @BeforeEach
    fun resetState() {
        authorized()
            .post("/api/reset")
            .then()
            .statusCode(200)
        authorized()
            .contentType(ContentType.JSON)
            .body("""{"fail":false}""")
            .post("/api/dlq/simulate")
            .then()
            .statusCode(200)
    }

    @Test
    fun healthAndStaticUiWork() {
        authorized()
            .get("/api/health")
            .then()
            .statusCode(200)
            .body("ok", equalTo(true))

        authorized()
            .get("/")
            .then()
            .statusCode(200)
            .header("Cache-Control", containsString("no-store"))
            .body(containsString("KoshKavach"))
            .body(containsString("styles.css?v="))
            .body(containsString("app.js?v="))

        authorized()
            .get("/styles.css")
            .then()
            .statusCode(200)
            .contentType(containsString("text/css"))
            .body(containsString("--bg: #0b0e14"))

        authorized()
            .get("/app.js")
            .then()
            .statusCode(200)
            .contentType(containsString("javascript"))
            .body(containsString("renderBudgetChart"))

        authorized()
            .get("/favicon.ico")
            .then()
            .statusCode(204)
    }

    @Test
    fun viewerRoleIsReadOnlyWhileAdminCanMutate() {
        authorized("VIEWER")
            .get("/api/state")
            .then()
            .statusCode(200)

        authorized("VIEWER")
            .contentType(ContentType.JSON)
            .body("""{"limit":250}""")
            .put("/api/budgets/blocked-project")
            .then()
            .statusCode(403)
            .body("error", containsString("Viewer role"))

        authorized()
            .contentType(ContentType.JSON)
            .body("""{"limit":250}""")
            .put("/api/budgets/demo-project")
            .then()
            .statusCode(200)

        authorized("VIEWER")
            .get("/api/budgets")
            .then()
            .statusCode(200)
            .body(containsString("demo-project"))

        authorized()
            .delete("/api/budgets/demo-project")
            .then()
            .statusCode(200)
        authorized()
            .delete("/api/budgets/demo-project")
            .then()
            .statusCode(404)
    }

    @Test
    fun invalidBudgetAndMalformedJsonReturnBadRequest() {
        authorized()
            .contentType(ContentType.JSON)
            .body("""{"limit":-5}""")
            .put("/api/budgets/demo-project")
            .then()
            .statusCode(400)

        authorized()
            .contentType(ContentType.JSON)
            .body("""{not json""")
            .put("/api/budgets/demo-project")
            .then()
            .statusCode(400)
    }

    @Test
    fun stateSupportsEtagCsvUploadMonthFilterAndDlqReplay() {
        val etag = authorized()
            .get("/api/state")
            .then()
            .statusCode(200)
            .extract()
            .header("ETag")

        authorized()
            .header("If-None-Match", etag)
            .get("/api/state")
            .then()
            .statusCode(304)

        authorized()
            .contentType(ContentType.JSON)
            .body("""{"limit":100}""")
            .put("/api/budgets/alpha")
            .then()
            .statusCode(200)

        authorized()
            .contentType(ContentType.JSON)
            .body("""{"fail":true}""")
            .post("/api/dlq/simulate")
            .then()
            .statusCode(200)

        authorized()
            .body(
                """
                ts,project,service,cost_usd
                2026-11-10T00:00:00Z,alpha,AmazonEC2,120
                2026-12-10T00:00:00Z,beta,AmazonS3,34
                """.trimIndent()
            )
            .post("/api/ingest/upload?name=sample.csv&reset=true")
            .then()
            .statusCode(200)
            .body("message", containsString("2 records"))

        authorized()
            .get("/api/state?month=2026-11")
            .then()
            .statusCode(200)
            .body("month", equalTo("2026-11"))
            .body("dlq.size()", equalTo(1))
            .body("projects.find { it.project == 'alpha' }.daily.size()", equalTo(1))

        authorized("VIEWER")
            .contentType(ContentType.JSON)
            .body("""{"enabled":true}""")
            .post("/api/sim/live")
            .then()
            .statusCode(403)

        authorized()
            .contentType(ContentType.JSON)
            .body("""{"enabled":true}""")
            .post("/api/sim/live")
            .then()
            .statusCode(200)

        authorized()
            .post("/api/check")
            .then()
            .statusCode(200)
            .body("message", containsString("live usage"))

        authorized()
            .contentType(ContentType.JSON)
            .body("""{"fail":false}""")
            .post("/api/dlq/simulate")
            .then()
            .statusCode(200)

        authorized()
            .post("/api/dlq/replay")
            .then()
            .statusCode(200)
            .body("replayed", equalTo(1))
            .body("remaining", equalTo(0))

        authorized()
            .get("/api/audit")
            .then()
            .statusCode(200)
            .body(containsString("ALERT_REPLAYED"))

        authorized()
            .delete("/api/budgets/alpha")
            .then()
            .statusCode(200)
    }

    @Test
    fun missingFileIsRejected() {
        authorized()
            .contentType(ContentType.JSON)
            .body("""{"path":"/definitely/not/here.csv"}""")
            .post("/api/ingest/file")
            .then()
            .statusCode(400)

        val temp = Files.createTempFile("kosh-test", ".csv")
        try {
            Files.writeString(temp, "ts,project,service,cost_usd\n2026-12-01T00:00:00Z,gamma,AmazonS3,15\n")
            authorized()
                .contentType(ContentType.JSON)
                .body("""{"path":"${temp.toString().replace("\\", "\\\\")}","reset":true}""")
                .post("/api/ingest/file")
                .then()
                .statusCode(202)

            var done = false
            for (i in 0 until 40) {
                val running = authorized().get("/api/state").then().statusCode(200).extract().path<Boolean>("ingest.running")
                val count = authorized().get("/api/state").then().statusCode(200).extract().path<Int>("ledgerRecords")
                if (!running && count == 1) {
                    done = true
                    break
                }
                Thread.sleep(50)
            }
            kotlin.test.assertTrue(done)
        } finally {
            Files.deleteIfExists(temp)
        }
    }
    // traces: REQ-ASSET-001
    @Test
    fun onlyCurrentVersionedAssetsAreCached() {
        val html = authorized().get("/").then().statusCode(200).extract().asString()
        for (asset in listOf("app.js", "styles.css")) {
            val versioned = Regex(Regex.escape(asset) + "\\?v=[0-9a-f]+").find(html)?.value
            kotlin.test.assertNotNull(versioned)
            authorized().get("/$versioned").then().statusCode(200)
                .header("Cache-Control", equalTo("public, max-age=31536000, immutable"))
            authorized().get("/$asset?v=wrong").then().statusCode(200)
                .header("Cache-Control", containsString("no-cache"))
            authorized().get("/$asset").then().statusCode(200)
                .header("Cache-Control", containsString("no-cache"))
        }
    }

    // traces: REQ-UI-001 REQ-EVAL-001
    @Test
    fun progressEndpointPreservesExistingStateAndReturnsNoReportPayload() {
        val state = authorized().get("/api/state").then().statusCode(200).extract()
        val progress = authorized("VIEWER").get("/api/ingest/status")
            .then().statusCode(200).extract()
        kotlin.test.assertEquals(state.path<Number>("reportVersion"), progress.path<Number>("reportVersion"))
        kotlin.test.assertEquals(state.path<Number>("stateVersion"), progress.path<Number>("stateVersion"))
        kotlin.test.assertEquals(state.path<Number>("ledgerRecords"), progress.path<Number>("ledgerRecords"))
        kotlin.test.assertFalse(progress.asString().contains("\"projects\""))
    }

    // traces: SEC-AUTH-001
    @Test
    fun missingForgedAndConflictingCredentialsFailClosed() {
        given().post("/api/reset").then().statusCode(401)
        for (path in listOf("/api;ignored/reset", "/api;ignored/budgets/forged")) {
            val status = given().contentType(ContentType.JSON).body("""{"limit":1}""")
                .request(if (path.endsWith("reset")) "POST" else "PUT", path).statusCode
            kotlin.test.assertTrue(status in setOf(400, 401, 404), "Unauthenticated matrix path returned $status")
        }
        given().header("X-Kavach-Role", "ADMIN").post("/api/reset").then().statusCode(401)
        given().header("Authorization", "Bearer mock-admin").post("/api/reset").then().statusCode(401)
        given().header("Authorization", "Bearer invalid").header("X-Kavach-Role", "ADMIN")
            .post("/api/reset").then().statusCode(401)
        authorized("VIEWER").header("X-Kavach-Role", "ADMIN").post("/api/reset").then().statusCode(403)
        authorized("VIEWER").get("/api/session").then().statusCode(200).body("role", equalTo("VIEWER"))
        authorized().get("/api/session").then().statusCode(200).body("role", equalTo("ADMIN"))
        given().get("/api/health").then().statusCode(200)
    }

    // traces: REQ-AWS-003
    @Test
    fun s3IngestionRequiresAnEnabledCloudBackend() {
        authorized().contentType(ContentType.JSON).body("""{"key":"usage.csv"}""")
            .post("/api/ingest/s3").then().statusCode(400)
        authorized("VIEWER").contentType(ContentType.JSON).body("""{"key":"usage.csv"}""")
            .post("/api/ingest/s3").then().statusCode(403)
    }

}
