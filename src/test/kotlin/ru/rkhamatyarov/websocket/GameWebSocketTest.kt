package ru.rkhamatyarov.websocket

import io.quarkus.test.common.http.TestHTTPResource
import io.quarkus.test.junit.QuarkusTest
import jakarta.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import ru.rkhamatyarov.service.RoomRegistry
import ru.rkhamatyarov.service.mvi.GameAction
import ru.rkhamatyarov.service.mvi.GameIntent
import ru.rkhamatyarov.service.mvi.HockeyGoal
import ru.rkhamatyarov.service.mvi.MviGameState
import ru.rkhamatyarov.service.mvi.PaddleSide
import ru.rkhamatyarov.service.mvi.TouchLedger
import ru.rkhamatyarov.service.mvi.TouchSource
import ru.rkhamatyarov.service.mvi.goalState
import ru.rkhamatyarov.service.mvi.touch
import tools.jackson.module.kotlin.jacksonObjectMapper
import tools.jackson.module.kotlin.readValue
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.milliseconds

@QuarkusTest
class GameWebSocketTest {
    @TestHTTPResource("/game")
    lateinit var gameUri: URI

    private val mapper = jacksonObjectMapper()

    @Inject
    lateinit var registry: RoomRegistry

    @Test
    fun `new player receives a full opening snapshot`() {
        val client = GameTestClient(wsUri())
        try {
            val initial = client.awaitSnapshot { it.fullState }
            assertTrue(initial.hasPaddle1Y() && initial.hasPaddle2Y())
            assertTrue(initial.hasPuckX() && initial.hasPuckY())
        } finally {
            client.close()
        }
    }

    @Test
    fun `later motion frames recover paddle positions when the movement frame was dropped`() {
        val roomId = "paddle-frames-${UUID.randomUUID()}"
        val client = GameTestClient(wsUri(roomId))
        try {
            client.awaitSnapshot { true }
            val state = MviGameState(paused = true, paddle1Y = 100.0, paddle2Y = 450.0)

            assertTrue(registry.get(roomId).dispatch(GameIntent.Reliable(GameAction.RestoreSnapshot(state))))
            client.awaitSnapshot { it.hasPaddle1Y() && it.paddle1Y == 100.0 }

            val later = client.awaitSnapshot { true }

            assertTrue(later.hasPaddle1Y(), "Lost motion update leaves the opponent paddle stale")
            assertTrue(later.hasPaddle2Y(), "Lost motion update leaves the player paddle stale")
            assertEquals(state.paddle1Y, later.paddle1Y)
            assertEquals(state.paddle2Y, later.paddle2Y)
            assertTrue(later.hasPuckX() && later.hasPuckY(), "Puck and paddles must share a snapshot")
        } finally {
            client.close()
        }
    }

    @Test
    fun `combination is owned by sender recorded and cleared for both clients`() =
        runBlocking<Unit> {
            val roomId = "combination-${UUID.randomUUID()}"
            val a = GameTestClient(wsUri(roomId, "A"))
            val b = GameTestClient(wsUri(roomId, "B"))
            try {
                a.send(combinationCommand())
                awaitMessageType(a, "COMBINATION_ACCEPTED")
                val room = registry.get(roomId)
                val applied = withTimeout(5000.milliseconds) { room.reliableState.first { it.lines.size == 1 } }
                assertEquals(true, applied.paused)
                assertEquals(PaddleSide.A, applied.lines.single().ownerSide)
                assertEquals("triangle", applied.lines.single().combinationId)
                assertEquals(160.0, applied.lines.single().points.first().x)
                assertEquals(1, room.getReplayLog().count { it.action is GameAction.ApplyCombination })
                b.awaitSnapshot { it.linesCount == 1 }

                a.send("""{"type":"APPLY_COMBINATION","data":{"lines":[]}}""")
                awaitMessageType(a, "COMBINATION_ACCEPTED")
                withTimeout(5000.milliseconds) { room.reliableState.first { it.lines.isEmpty() } }
                b.awaitSnapshot { it.fullState && it.linesCount == 0 }
            } finally {
                a.close()
                b.close()
            }
        }

    @Test
    fun `invalid combination never enters the replay log`() {
        val roomId = "invalid-combination-${UUID.randomUUID()}"
        val client = GameTestClient(wsUri(roomId))
        try {
            client.send(combinationCommand().replace("0.2", "-0.2"))
            awaitMessageType(client, "ERROR")
            assertEquals(0, registry.get(roomId).getReplayLog().count { it.action is GameAction.ApplyCombination })
        } finally {
            client.close()
        }
    }

    @Test
    fun `hockey goal awards points and broadcasts its own highlight`() {
        val roomId = "hockey-${UUID.randomUUID()}"
        val client = GameTestClient(wsUri(roomId, "A"))
        try {
            client.awaitSnapshot { it.fullState }
            val room = registry.get(roomId)
            val initial = goalState()
            val contacts =
                listOf(touch(TouchSource.PADDLE)) + (1..5).map { touch(TouchSource.DRAWN_LINE, id = "line:$it") }
            val armed =
                initial.copy(
                    paused = true,
                    combo = initial.combo.copy(hockeyGoal = HockeyGoal(points = 4)),
                    touchLedger = TouchLedger(contacts),
                )
            assertTrue(room.dispatch(GameIntent.Reliable(GameAction.RestoreSnapshot(armed))))
            client.awaitSnapshot { it.paused && it.puckX == armed.puck.x }
            assertTrue(room.dispatch(GameIntent.Reliable(GameAction.TogglePause)))

            val message = awaitMessageType(client, "HOCKEY_GOAL_SCORED")
            assertEquals("A", message["side"])
            assertEquals(5, message["chainLength"])
            assertEquals(4, message["points"])
            client.awaitSnapshot { it.scoreA == 4 }
        } finally {
            client.close()
        }
    }

    private fun combinationCommand(): String =
        """{"type":"APPLY_COMBINATION","data":{"id":"triangle","lines":[""" +
            """{"points":[{"x":0.2,"y":0.3},{"x":0.3,"y":0.4}],"width":5}]}}"""

    @Test
    fun `P2P telemetry with invalid status returns error`() {
        // g
        val client = GameTestClient(wsUri())

        // w
        client.send("""{"type":"P2P_TELEMETRY","data":{"status":"bogus","peerId":"peer-1"}}""")

        // t
        val error = awaitMessageType(client, "ERROR")
        assertEquals(true, (error["message"] as String).contains("status"))

        client.close()
    }

    @Test
    fun `P2P telemetry with valid status is not rejected`() {
        // g
        val client = GameTestClient(wsUri())

        // w
        client.send("""{"type":"P2P_TELEMETRY","data":{"status":"success","peerId":"peer-1"}}""")

        // t
        val deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(1L)
        while (System.nanoTime() < deadlineNs) {
            val message = client.poll(1L) ?: break
            if (parse(message)["type"] == "ERROR") fail("Valid P2P telemetry was rejected: $message")
        }

        client.close()
    }

    @Test
    fun `cursor move is broadcast to other room clients without local echo`() {
        // g
        val roomId = "cursor-${UUID.randomUUID()}"
        val sender = GameTestClient(wsUri(roomId))
        val receiver = GameTestClient(wsUri(roomId))

        // w
        repeat(5) {
            sender.send("""{"type":"CURSOR_MOVE","data":{"x":123.0,"y":234.0}}""")
            val cursor = receiver.pollTyped("CURSOR_MOVE", 1L)
            if (cursor != null) {
                assertEquals(123.0, cursor["x"] as Double, 0.001)
                assertEquals(234.0, cursor["y"] as Double, 0.001)
                assertEquals(true, (cursor["playerId"] as String).isNotBlank())
                assertNoMessageType(sender)
                sender.close()
                receiver.close()
                return
            }
        }

        sender.close()
        receiver.close()
        fail("Expected receiver to get a CURSOR_MOVE frame")
    }

    private fun wsUri(
        roomId: String = "test-${UUID.randomUUID()}",
        side: String = "B",
    ): URI = URI("ws", null, gameUri.host, gameUri.port, gameUri.path, "roomId=$roomId&side=$side", null)

    private fun parse(json: String): Map<String, Any?> = mapper.readValue(json)

    private fun awaitMessageType(
        client: GameTestClient,
        type: String,
    ): Map<String, Any?> =
        client.pollTyped(type, 5L)
            ?: fail("Expected a $type frame from the game socket")

    private fun assertNoMessageType(
        client: GameTestClient,
        type: String = "CURSOR_MOVE",
    ) {
        val deadlineNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(350L)
        while (System.nanoTime() < deadlineNs) {
            val message = client.poll(1L) ?: return
            if (parse(message)["type"] == type) fail("Unexpected $type frame: $message")
        }
    }

    private fun GameTestClient.pollTyped(
        type: String,
        timeoutSeconds: Long,
    ): Map<String, Any?>? {
        val deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds)
        while (System.nanoTime() < deadlineNs) {
            val message = poll(1L) ?: continue
            val parsed = parse(message)
            if (parsed["type"] == type) return parsed
        }
        return null
    }
}
