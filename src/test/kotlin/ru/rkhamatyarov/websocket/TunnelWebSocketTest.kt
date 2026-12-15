package ru.rkhamatyarov.websocket

import io.quarkus.test.common.http.TestHTTPResource
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.QuarkusTestProfile
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured
import org.hamcrest.Matchers.equalTo
import ru.rkhamatyarov.proto.TunnelSnapshot
import ru.rkhamatyarov.proto.TunnelStateDelta
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.fail

class TunnelEnabledProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> = mapOf("remimho.tunnel.enabled" to "true")
}

@QuarkusTest
@TestProfile(TunnelEnabledProfile::class)
class TunnelWebSocketTest {
    @TestHTTPResource("/game")
    lateinit var gameUri: URI

    @Test
    fun `started room rejects plain and malformed switches then accepts one explicit reset`() {
        val uri = URI.create(gameUri.toString().replaceFirst("http", "ws") + "?roomId=tunnel-recovery")
        val client = GameTestClient(uri)
        try {
            client.awaitSnapshot { it.fullState }
            client.send("""{"type":"MOVE_PADDLE","data":{"y":150}}""")
            client.awaitSnapshot { it.hasPaddle2Y() && it.paddle2Y == 100.0 }
            client.send("""{"type":"TUNNEL_SWITCH"}""")
            assertEquals("ROOM_NOT_IDLE", awaitError(client))
            client.send("""{"type":"TUNNEL_SWITCH","data":{"reset":false}}""")
            assertEquals("ROOM_NOT_IDLE", awaitError(client))
            for (value in listOf("\"true\"", "null", "1")) {
                client.send("""{"type":"TUNNEL_SWITCH","data":{"reset":$value}}""")
                assertEquals("TUNNEL_INVALID_RESET", awaitError(client))
            }
            client.awaitSnapshot { it.hasPaddle2Y() && it.paddle2Y == 100.0 }
            client.send("""{"type":"TUNNEL_SWITCH","data":{"reset":true}}""")
            val opening = snapshot(client.awaitTunnelFrame(), 1).motion
            assertTrue(opening.readyToServe)
            assertEquals(0, opening.scoreA)
            assertEquals(0, opening.scoreB)
        } finally {
            client.close()
        }
    }

    private fun awaitError(client: GameTestClient): String {
        val mapper = jacksonObjectMapper()
        repeat(5) {
            val message = client.poll(1L) ?: return@repeat
            val data = mapper.readTree(message)
            if (data.path("type").stringValue() == "ERROR") {
                return data.path("message").stringValue() ?: fail("Missing switch rejection message")
            }
        }
        fail("Expected switch rejection")
    }

    @Test
    fun `switch stays in room and reconnect starts with an authoritative snapshot`() {
        RestAssured.get("/api/v1/game/client-config").then().body("tunnelMode", equalTo(true))
        val uri = URI.create(gameUri.toString().replaceFirst("http", "ws") + "?roomId=tunnel-test")
        val first = GameTestClient(uri)
        try {
            first.awaitSnapshot { it.fullState }
            first.send("""{"type":"TUNNEL_SWITCH"}""")
            val opening = snapshot(first.awaitTunnelFrame(), 1)
            assertTrue(opening.motion.readyToServe)
            first.send("""{"type":"TUNNEL_SERVE"}""")
            val next = motion(first.awaitTunnelFrame())
            assertTrue(next.step > opening.motion.step)
            assertNotEquals(opening.motion.puckZ, next.puckZ)
            assertTrue(motion(first.awaitTunnelFrame()).step > next.step)
        } finally {
            first.close()
        }

        val joined = GameTestClient(uri)
        try {
            assertTrue(snapshot(joined.awaitTunnelFrame(), 1).motion.step > 0L)
            joined.send("""{"type":"TUNNEL_REPLAY"}""")
            var replay: ByteArray
            do {
                replay = joined.awaitTunnelFrame()
            } while (replay[1] == 2.toByte())
            assertEquals(0L, snapshot(replay, 3).motion.step)
            assertTrue(motion(joined.awaitTunnelFrame()).step > 0L)
        } finally {
            joined.close()
        }
    }

    private fun snapshot(
        frame: ByteArray,
        kind: Int,
    ): TunnelSnapshot {
        assertEquals(kind, frame[1].toInt())
        return TunnelSnapshot.parseFrom(frame.copyOfRange(2, frame.size))
    }

    private fun motion(frame: ByteArray): TunnelStateDelta {
        assertEquals(2, frame[1].toInt())
        return TunnelStateDelta.parseFrom(frame.copyOfRange(2, frame.size))
    }
}
