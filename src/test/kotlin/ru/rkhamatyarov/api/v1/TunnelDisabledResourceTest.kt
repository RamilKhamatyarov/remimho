package ru.rkhamatyarov.api.v1

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.QuarkusTestProfile
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.Test

class TunnelDisabledProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> = mapOf("remimho.tunnel.enabled" to "false")
}

@QuarkusTest
@TestProfile(TunnelDisabledProfile::class)
class TunnelDisabledResourceTest {
    @Test
    fun `explicit opt out is reported to clients`() {
        given().get("/api/v1/game/client-config").then().body("tunnelMode", equalTo(false))
    }
}
