package ru.rkhamatyarov.api.v1

import io.quarkus.test.junit.QuarkusTest
import io.restassured.RestAssured
import jakarta.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.Test
import ru.rkhamatyarov.mapping.proto.toDelta
import ru.rkhamatyarov.model.PowerUpType
import ru.rkhamatyarov.model.SpeedConfig
import ru.rkhamatyarov.service.RoomRegistry
import ru.rkhamatyarov.service.StateHistory
import ru.rkhamatyarov.service.mvi.GameAction
import ru.rkhamatyarov.service.mvi.GameIntent
import ru.rkhamatyarov.service.mvi.MviGameState
import ru.rkhamatyarov.service.mvi.MviPuck
import ru.rkhamatyarov.service.mvi.MviScore
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@QuarkusTest
class GameResourceTest {
    @Inject
    lateinit var history: StateHistory

    @Inject
    lateinit var roomRegistry: RoomRegistry

    @Test
    fun `tunnel mode is enabled by default`() {
        RestAssured.get("/api/v1/game/client-config").then().body("tunnelMode", equalTo(true))
    }

    @Test
    fun `test invalid endpoint returns 404`() {
        RestAssured
            .given()
            .`when`()
            .get("/api/v1/invalid/endpoint")
            .then()
            .statusCode(404)
    }

    @Test
    fun `test invalid websocket path returns error`() {
        RestAssured
            .given()
            .`when`()
            .get("/api/v1/invalid/ws")
            .then()
            .statusCode(404)
    }

    @Test
    fun `test multiple concurrent stats requests`() {
        val requests =
            (1..10).map {
                Thread {
                    RestAssured
                        .given()
                        .`when`()
                        .get("/api/v1/game/statistics")
                        .then()
                        .statusCode(200)
                }
            }

        requests.forEach { it.start() }
        requests.forEach { it.join() }
    }

    @Test
    fun `test time travel endpoint restores saved snapshot and clears future`() {
        val restored =
            MviGameState(
                puck = MviPuck(x = 111.0, y = 222.0),
                score = MviScore(playerA = 3, playerB = 4),
                paused = true,
            )
        history.clear()
        history.add(restored.toDelta().toByteArray())
        defaultRoom().dispatch(
            GameIntent.Reliable(
                GameAction.RestoreSnapshot(
                    MviGameState(
                        puck = MviPuck(x = 700.0, y = 500.0),
                        score = MviScore(playerA = 99),
                    ),
                ),
            ),
        )

        RestAssured
            .given()
            .contentType("application/json")
            .body("""{"offset":0.0}""")
            .`when`()
            .post("/api/v1/game/time-travel")
            .then()
            .statusCode(200)
            .body("message", equalTo("Timeline restored"))
            .body("puckX", equalTo(111.0f))
            .body("puckY", equalTo(222.0f))

        val state = awaitDefaultState { it.puck.x == 111.0 && it.puck.y == 222.0 }
        assertEquals(111.0, state.puck.x, 0.0001)
        assertEquals(222.0, state.puck.y, 0.0001)
        assertEquals(3, state.score.playerA)
        assertEquals(0, history.size())
    }

    @Test
    fun `time travel restores the speed rules that were active at that moment`() {
        val earlierRules = SpeedConfig(baseMultiplier = 1.7, rallyGrowthPerHit = 1.12, maxRallySpeed = 2_000.0)
        history.clear()
        history.add(
            MviGameState(
                puck = MviPuck(x = 123.0, y = 234.0),
                speedConfig = earlierRules,
                paused = true,
            ).toDelta().toByteArray(),
        )
        defaultRoom().dispatch(GameIntent.Reliable(GameAction.ApplySpeedConfig(SpeedConfig(baseMultiplier = 3.0))))

        RestAssured
            .given()
            .contentType("application/json")
            .body("""{"offset":0.0}""")
            .`when`()
            .post("/api/v1/game/time-travel")
            .then()
            .statusCode(200)

        val state = awaitDefaultState { it.puck.x == 123.0 && it.puck.y == 234.0 }
        assertEquals(earlierRules, state.speedConfig, "a rewind must not silently reset the speed rules to defaults")
    }

    @Test
    fun `test game ai-opponent endpoint updates bot config`() {
        val roomId = "game-ai-${System.nanoTime()}"

        RestAssured
            .given()
            .contentType("application/json")
            .body(
                """
                {
                  "roomId": "$roomId",
                  "enabled": true,
                  "reactionDelayMs": 120,
                  "aimError": 4,
                  "predictionDepth": 2,
                  "aggression": 0.8
                }
                """.trimIndent(),
            ).`when`()
            .post("/api/v1/game/ai-opponent")
            .then()
            .statusCode(200)
            .body("applied", equalTo(true))
            .body("roomId", equalTo(roomId))
            .body("reactionDelayMs", equalTo(120))
            .body("aimError", equalTo(4.0f))
            .body("predictionDepth", equalTo(2))
            .body("aggression", equalTo(0.8f))

        val state = awaitRoomState(roomId) { it.aiConfig.reactionDelayMs == 120L }
        assertEquals(120L, state.aiConfig.reactionDelayMs)
        assertEquals(4.0, state.aiConfig.aimError, 0.0001)
        assertEquals(2, state.aiConfig.predictionDepth)
        assertEquals(0.8, state.aiConfig.aggression, 0.0001)
    }

    @Test
    fun `test powerup spawn endpoint dispatches reliable room intent`() {
        val roomId = "rest-powerup-${System.nanoTime()}"

        RestAssured
            .given()
            .contentType("application/json")
            .body("""{"type":"MAGNET_BALL"}""")
            .`when`()
            .post("/api/v1/game/powerup/spawn?roomId=$roomId")
            .then()
            .statusCode(200)
            .body("type", equalTo("MAGNET_BALL"))
            .body("roomId", equalTo(roomId))

        runBlocking {
            withTimeout(AWAIT_TIMEOUT) {
                roomRegistry.get(roomId).reliableState.first { state ->
                    state.powerUps.any { it.type == PowerUpType.MAGNET_BALL }
                }
            }
        }
    }

    @Test
    fun `test invalid powerup spawn type returns bad request`() {
        RestAssured
            .given()
            .contentType("application/json")
            .body("""{"type":"NOT_A_POWERUP"}""")
            .`when`()
            .post("/api/v1/game/powerup/spawn")
            .then()
            .statusCode(400)
            .body("error", equalTo("Invalid power-up type: NOT_A_POWERUP"))
    }

    @Test
    fun `rabbit is available through live API and ghost is rejected`() {
        val roomId = "rabbit-api-${System.nanoTime()}"
        RestAssured.given()
            .contentType("application/json")
            .body("""{"type":"RABBIT_MODE"}""")
            .post("/api/v1/game/powerup/spawn?roomId=$roomId")
            .then()
            .statusCode(200)
            .body("type", equalTo("RABBIT_MODE"))
        awaitRoomState(roomId) { state -> state.powerUps.any { it.type == PowerUpType.RABBIT_MODE } }
        RestAssured.given()
            .contentType("application/json")
            .body("""{"type":"GHOST_MODE"}""")
            .post("/api/v1/game/powerup/spawn?roomId=$roomId")
            .then()
            .statusCode(400)
    }

    private fun defaultRoom() = roomRegistry.get(RoomRegistry.DEFAULT_ROOM_ID)

    private fun awaitDefaultState(predicate: (MviGameState) -> Boolean): MviGameState =
        awaitRoomState(RoomRegistry.DEFAULT_ROOM_ID, predicate)

    private fun awaitRoomState(
        roomId: String,
        predicate: (MviGameState) -> Boolean,
    ): MviGameState =
        runBlocking {
            withTimeout(AWAIT_TIMEOUT) {
                roomRegistry.get(roomId).reliableState.first(predicate)
            }
        }

    private companion object {
        private val AWAIT_TIMEOUT = 5.seconds
    }
}
