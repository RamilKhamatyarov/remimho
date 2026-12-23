package ru.rkhamatyarov.service

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import ru.rkhamatyarov.api.v1.payload.AiOpponentConfigRequest
import ru.rkhamatyarov.config.ComboSettings
import ru.rkhamatyarov.determinism.MviGameStateEncoder
import ru.rkhamatyarov.determinism.hashOf
import ru.rkhamatyarov.model.AiOpponentConfig
import ru.rkhamatyarov.proto.ReplayFile
import ru.rkhamatyarov.replay.HeadlessReplayImporter
import ru.rkhamatyarov.replay.ReplayConverter
import ru.rkhamatyarov.service.mvi.GameAction
import ru.rkhamatyarov.service.mvi.GameIntent
import ru.rkhamatyarov.service.mvi.HockeyGoal
import ru.rkhamatyarov.service.mvi.MviGameState
import ru.rkhamatyarov.service.mvi.PaddleSide
import ru.rkhamatyarov.telemetry.CaptureDossier
import ru.rkhamatyarov.telemetry.CaptureRecorder
import ru.rkhamatyarov.telemetry.MonitoredReducer
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PowerPlayTest {
    @Test
    fun `shared preset uses canonical owned mirrored lines`() {
        val state = MviGameState()
        val a = PassingPresetCatalog.powerPlay(PaddleSide.A, state, 0)
        val b = PassingPresetCatalog.powerPlay(PaddleSide.B, state, 0)
        assertEquals(5, a.lines.size)
        assertEquals(5, b.lines.size)
        assertEquals(5, a.lines.map { it.id }.distinct().size)
        for ((left, right) in a.lines.zip(b.lines)) {
            assertEquals(PaddleSide.A, left.ownerSide)
            assertEquals(PaddleSide.B, right.ownerSide)
            assertEquals("power-play", left.combinationId)
            assertEquals(left.combinationId, right.combinationId)
            for ((p, q) in left.points.zip(right.points)) {
                assertEquals(state.canvasWidth, p.x + q.x, 1e-10)
                assertEquals(p.y, q.y)
            }
        }
    }

    @Test
    fun `bot placement respects pause settings cooldown and existing presets`() {
        val bot = BotController("cooldown")
        val start = MviGameState()
        assertNull(bot.nextCombination(start.copy(paused = true), 0))
        assertNull(bot.nextCombination(start.copy(combo = start.combo.copy(enabled = false)), 0))
        assertNull(bot.nextCombination(start.copy(aiConfig = start.aiConfig.copy(enabled = false)), 0))
        val first = assertNotNull(bot.nextCombination(start, 0))
        assertNull(bot.nextCombination(start, INTERVAL - 1))
        assertNull(bot.nextCombination(start.copy(lines = first.lines), INTERVAL))
        assertNotNull(bot.nextCombination(start, INTERVAL))
        bot.resetMatch()
        assertNotNull(bot.nextCombination(start, 0))
    }

    @Test
    fun `live bot placement pauses then resumes and replays as recorded input`() =
        runTest {
            val room = GameRoom("power-play", scope = backgroundScope, autoPowerUpsEnabled = false)
            val initial = room.reliableState.value

            fun apply(action: GameAction) {
                assertTrue(room.dispatch(GameIntent.Reliable(action)))
                runCurrent()
            }

            apply(GameAction.Tick(0.016, 1))
            val placed = room.reliableState.value
            assertTrue(placed.paused)
            assertEquals(5, placed.lines.size)
            assertTrue(placed.lines.all { it.ownerSide == PaddleSide.A && it.combinationId == "power-play" })
            apply(GameAction.Tick(0.016, 10_000_000L))
            assertEquals(0, room.getReplayLog().count { it.action is GameAction.MovePaddle })

            apply(GameAction.TogglePause)
            for (step in 1..30) apply(GameAction.Tick(0.016, (step + 1) * 16_000_000L))
            assertFalse(room.reliableState.value.paused)
            assertTrue(room.getReplayLog().any { it.action is GameAction.MovePaddle })
            apply(GameAction.ClearLines)
            apply(GameAction.Tick(0.016, INTERVAL))
            assertTrue(room.reliableState.value.lines.isEmpty())
            apply(GameAction.Tick(0.016, INTERVAL + 1))
            assertTrue(room.reliableState.value.paused)
            assertEquals(5, room.reliableState.value.lines.size)

            apply(GameAction.Reset)
            room.registerHumanSide(PaddleSide.A)
            apply(GameAction.Tick(0.016, 0))
            assertTrue(room.reliableState.value.lines.isEmpty())
            room.unregisterHumanSide(PaddleSide.A)
            apply(GameAction.Tick(0.016, 16_000_000L))
            assertTrue(room.reliableState.value.paused)

            val intents = room.getReplayLog()
            assertEquals(3, intents.count { it.action is GameAction.ApplyCombination })
            val replay =
                ReplayFile.newBuilder()
                    .setVersion("3")
                    .setStartingState(ReplayConverter.stateToSnapshot(initial))
                    .addAllIntents(intents.map { checkNotNull(ReplayConverter.toProto(it)) })
                    .build()
            val imported = HeadlessReplayImporter().import(replay).finalState
            assertEquals(MviGameStateEncoder.hashOf(room.reliableState.value), MviGameStateEncoder.hashOf(imported))
        }

    @Test
    fun `room captures validated settings once and exports them in diagnostics`() {
        val captured = HockeyGoal(6, 8_000_000_000L, 4)
        val settings = ComboSettings()
        settings.hockeyGoalThreshold = captured.threshold
        settings.hockeyGoalWindowNs = captured.windowNs
        settings.hockeyGoalPoints = captured.points
        val registry = RoomRegistry(MonitoredReducer(), settings)
        try {
            val room = registry.get("settings")
            settings.hockeyGoalThreshold = 8
            assertFailsWith<IllegalArgumentException> { registry.get("invalid") }
            val state = room.reliableState.value
            assertEquals(captured, state.combo.hockeyGoal)
            assertEquals(AiOpponentConfig(true, 240, 14.0, 1, 0.30), state.aiConfig)
            assertEquals(state.aiConfig, AiOpponentConfigRequest().toDomain())
            assertFailsWith<IllegalArgumentException> { HockeyGoal(windowNs = -1) }
            assertFailsWith<IllegalArgumentException> { HockeyGoal(points = 0) }

            val recorder = CaptureRecorder()
            recorder.record(state, state, GameAction.Tick(0.016, 1), emptyList(), emptyList())
            val dossier = CaptureDossier.build(room.id, "test", recorder.capture())
            val exported = assertNotNull(dossier.segments.single().settings.combo.hockeyGoal)
            assertEquals(captured.threshold, exported.threshold)
            assertEquals(captured.windowNs, exported.windowNs)
            assertEquals(captured.points, exported.points)
        } finally {
            registry.shutdown()
        }
    }

    private companion object {
        const val INTERVAL = 15_000_000_000L
    }
}
