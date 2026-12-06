package dev.koshkavach.app

import io.quarkus.test.junit.QuarkusTest
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.nio.file.Files

@QuarkusTest
class ApiTest {

    @BeforeEach
    fun resetState() {
        given()
            .header("X-Kavach-Role", "ADMIN")
            .post("/api/reset")
            .then()
            .statusCode(200)
        given()
            .header("X-Kavach-Role", "ADMIN")
            .contentType(ContentType.JSON)
            .body("""{"fail":false}""")
            .post("/api/dlq/simulate")
            .then()
            .statusCode(200)
    }

    @Test
    fun healthAndStaticUiWork() {
        given()
            .get("/api/health")
            .then()
            .statusCode(200)
            .body("ok", equalTo(true))

        given()
            .get("/")
            .then()
            .statusCode(200)
            .header("Cache-Control", containsString("no-store"))
            .body(containsString("KoshKavach"))
            .body(containsString("styles.css?v="))
            .body(containsString("app.js?v="))

        given()
            .get("/styles.css")
            .then()
            .statusCode(200)
            .contentType(containsString("text/css"))
            .body(containsString("--bg: #0b0e14"))

        given()
            .get("/app.js")
            .then()
            .statusCode(200)
            .contentType(containsString("javascript"))
            .body(containsString("renderBudgetChart"))

        given()
            .get("/favicon.ico")
            .then()
            .statusCode(204)
    }

    @Test
    fun viewerRoleIsReadOnlyWhileAdminCanMutate() {
        given()
            .header("X-Kavach-Role", "VIEWER")
            .get("/api/state")
            .then()
            .statusCode(200)

        given()
            .header("X-Kavach-Role", "VIEWER")
            .contentType(ContentType.JSON)
            .body("""{"limit":250}""")
            .put("/api/budgets/blocked-project")
            .then()
            .statusCode(403)
            .body("error", containsString("Viewer role"))

        given()
            .header("X-Kavach-Role", "ADMIN")
            .contentType(ContentType.JSON)
            .body("""{"limit":250}""")
            .put("/api/budgets/demo-project")
            .then()
            .statusCode(200)

        given()
            .header("X-Kavach-Role", "VIEWER")
            .get("/api/budgets")
            .then()
            .statusCode(200)
            .body(containsString("demo-project"))

        given()
            .header("X-Kavach-Role", "ADMIN")
            .delete("/api/budgets/demo-project")
            .then()
            .statusCode(200)
        given()
            .header("X-Kavach-Role", "ADMIN")
            .delete("/api/budgets/demo-project")
            .then()
            .statusCode(404)
    }

    @Test
    fun invalidBudgetAndMalformedJsonReturnBadRequest() {
        given()
            .contentType(ContentType.JSON)
            .body("""{"limit":-5}""")
            .put("/api/budgets/demo-project")
            .then()
            .statusCode(400)

        given()
            .contentType(ContentType.JSON)
            .body("""{not json""")
            .put("/api/budgets/demo-project")
            .then()
            .statusCode(400)
    }

    @Test
    fun stateSupportsEtagCsvUploadMonthFilterAndDlqReplay() {
        val etag = given()
            .get("/api/state")
            .then()
            .statusCode(200)
            .extract()
            .header("ETag")

        given()
            .header("If-None-Match", etag)
            .get("/api/state")
            .then()
            .statusCode(304)

        given()
            .contentType(ContentType.JSON)
            .body("""{"limit":100}""")
            .put("/api/budgets/alpha")
            .then()
            .statusCode(200)

        given()
            .contentType(ContentType.JSON)
            .body("""{"fail":true}""")
            .post("/api/dlq/simulate")
            .then()
            .statusCode(200)

        given()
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

        given()
            .get("/api/state?month=2026-11")
            .then()
            .statusCode(200)
            .body("month", equalTo("2026-11"))
            .body("dlq.size()", equalTo(1))
            .body("projects.find { it.project == 'alpha' }.daily.size()", equalTo(1))

        given()
            .header("X-Kavach-Role", "VIEWER")
            .contentType(ContentType.JSON)
            .body("""{"enabled":true}""")
            .post("/api/sim/live")
            .then()
            .statusCode(403)

        given()
            .contentType(ContentType.JSON)
            .body("""{"enabled":true}""")
            .post("/api/sim/live")
            .then()
            .statusCode(200)

        given()
            .post("/api/check")
            .then()
            .statusCode(200)
            .body("message", containsString("live usage"))

        given()
            .contentType(ContentType.JSON)
            .body("""{"fail":false}""")
            .post("/api/dlq/simulate")
            .then()
            .statusCode(200)

        given()
            .post("/api/dlq/replay")
            .then()
            .statusCode(200)
            .body("replayed", equalTo(1))
            .body("remaining", equalTo(0))

        given()
            .get("/api/audit")
            .then()
            .statusCode(200)
            .body(containsString("ALERT_REPLAYED"))

        given()
            .delete("/api/budgets/alpha")
            .then()
            .statusCode(200)
    }

    @Test
    fun missingFileIsRejected() {
        given()
            .contentType(ContentType.JSON)
            .body("""{"path":"/definitely/not/here.csv"}""")
            .post("/api/ingest/file")
            .then()
            .statusCode(400)

        val temp = Files.createTempFile("kosh-test", ".csv")
        try {
            Files.writeString(temp, "ts,project,service,cost_usd\n2026-12-01T00:00:00Z,gamma,AmazonS3,15\n")
            given()
                .contentType(ContentType.JSON)
                .body("""{"path":"${temp.toString().replace("\\", "\\\\")}","reset":true}""")
                .post("/api/ingest/file")
                .then()
                .statusCode(202)

            var done = false
            for (i in 0 until 40) {
                val running = given().get("/api/state").then().statusCode(200).extract().path<Boolean>("ingest.running")
                val count = given().get("/api/state").then().statusCode(200).extract().path<Int>("ledgerRecords")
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
}
