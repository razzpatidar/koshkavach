package dev.koshkavach.app

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.QuarkusTestProfile
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import org.junit.jupiter.api.Test

class NoCredentialsProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> = mapOf(
        "kavach.admin-token" to "", "kavach.viewer-token" to "", "kavach.demo-auth" to "false"
    )
}

@QuarkusTest
@TestProfile(NoCredentialsProfile::class)
class ClosedApiTest {
    // traces: SEC-AUTH-001
    @Test
    fun noConfiguredCredentialsKeepApiClosedAndHealthPublic() {
        given().get("/api/health").then().statusCode(200)
        given().get("/api/state").then().statusCode(401)
        given().header("X-Kavach-Role", "ADMIN").post("/api/reset").then().statusCode(401)
        given().header("Authorization", "Bearer test-only-admin-token-00000000000000000000")
            .post("/api/reset").then().statusCode(401)
    }
}
