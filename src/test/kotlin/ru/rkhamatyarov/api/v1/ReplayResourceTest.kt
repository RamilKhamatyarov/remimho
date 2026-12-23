package ru.rkhamatyarov.api.v1

import io.quarkus.test.junit.QuarkusTest
import io.restassured.RestAssured
import jakarta.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import ru.rkhamatyarov.proto.ReplayFile
import ru.rkhamatyarov.replay.HeadlessReplayImporter
import ru.rkhamatyarov.service.RoomRegistry
import ru.rkhamatyarov.service.mvi.GameAction
import ru.rkhamatyarov.service.mvi.GameIntent
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@QuarkusTest
class ReplayResourceTest {
    @Inject
    lateinit var registry: RoomRegistry

    @Test
    fun `export of a new room preserves its bot settings and recorded placement`() =
        runBlocking {
            val room = registry.get("export-${UUID.randomUUID()}")
            assertTrue(room.dispatch(GameIntent.Reliable(GameAction.MovePaddle(300.0))))
            assertTrue(room.dispatch(GameIntent.Reliable(GameAction.Tick(0.016, 16_000_000L))))
            val live = withTimeout(5.seconds) { room.reliableState.first { it.paused && it.lines.size == 5 } }

            val bytes =
                RestAssured.get("/api/v1/replay/export/{roomId}", room.id)
                    .then().statusCode(200).extract().asByteArray()
            val replay = ReplayFile.parseFrom(bytes)
            assertTrue(replay.hasStartingState())
            assertEquals(240L, replay.startingState.aiReactionDelayMs)
            assertTrue(replay.startingState.combo.hasHockeyGoal())
            assertEquals(1, replay.intentsList.count { it.hasApplyCombination() })
            assertEquals(live, HeadlessReplayImporter().import(replay).finalState)
        }
}
