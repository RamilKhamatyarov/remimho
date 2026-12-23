package ru.rkhamatyarov.service.mvi

import org.junit.jupiter.api.Test
import ru.rkhamatyarov.config.ComboSettings
import ru.rkhamatyarov.determinism.MviGameStateEncoder
import ru.rkhamatyarov.determinism.hashOf
import ru.rkhamatyarov.proto.ReplayFile
import ru.rkhamatyarov.replay.HeadlessReplayImporter
import ru.rkhamatyarov.replay.ReplayConverter
import ru.rkhamatyarov.service.PassingPresetCatalog
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HockeyGoalTest {
    private val config = ComboSettings().snapshot()

    @Test
    fun `hockey goal suffix applies the same freshness and breaker rules on both sides`() {
        for (side in PaddleSide.entries) {
            val entries = chain(side, 5)
            val paddle = entries.first()
            val lines = entries.drop(1)
            val wall = touch(TouchSource.WALL, null)
            val neutral = listOf(touch(TouchSource.BUMPER, null), touch(TouchSource.POWER_UP, null))
            val cases =
                listOf(
                    Triple("five at the freshness boundary", entries, 5),
                    Triple("four", entries.dropLast(1), 0),
                    Triple("six", chain(side, 6), 6),
                    Triple("no paddle", lines, 0),
                    Triple("repeated line", entries.dropLast(1) + listOf(lines[1], lines[1]), 0),
                    Triple("neutral", entries.take(3) + neutral + entries.drop(3), 5),
                    Triple("older wall", listOf(wall) + entries, 5),
                    Triple("wall", listOf(paddle, wall) + lines, 0),
                )
            for ((label, history, expected) in cases) {
                assertEquals(expected, evaluate(history, side), "$side $label")
            }
            val breakers =
                listOf(
                    touch(TouchSource.PADDLE, side.opponent()),
                    touch(TouchSource.DRAWN_LINE, side.opponent()),
                    touch(TouchSource.DRAWN_LINE, null),
                )
            for (breaker in breakers) assertEquals(0, evaluate(entries.take(2) + breaker + entries.drop(2), side))
            assertEquals(0, evaluate(listOf(paddle) + lines, side, elapsedNs = WINDOW + 1))
            assertEquals(0, evaluate(entries, side, elapsedNs = -1))
            assertEquals(0, evaluate(entries, side, settings = config.copy(enabled = false)))
            assertEquals(0, evaluate(entries, side, settings = config.copy(hockeyGoal = null)))
        }
    }

    @Test
    fun `a real owned teleport supplies the fifth line contact`() {
        val side = PaddleSide.A
        val entry = MviLine("entry", listOf(MviPoint(200.0, 200.0), MviPoint(200.0, 400.0)), ownerSide = side)
        val exit = MviLine("exit", listOf(MviPoint(400.0, 200.0), MviPoint(400.0, 400.0)), ownerSide = side)
        val initial =
            MviGameState(
                puck = MviPuck(x = 199.0, y = 300.0, vx = 100.0, vy = 0.0),
                lines = listOf(entry, exit),
                teleports = mapOf(entry.id to exit.id),
                combo = config,
                touchLedger = TouchLedger(chain(side, 4)),
            )
        val after = reduce(initial, tick())
        assertEquals(400.0, after.puck.x)
        assertEquals(entry.id, after.touchLedger.entries.last().identifier)
        assertEquals(5, evaluate(after.touchLedger.entries, side))
    }

    @Test
    fun `score pays one tier before clearing the chain`() {
        for (side in PaddleSide.entries) {
            for (lineCount in 2..6) {
                val state = goalState(side).copy(combo = config, touchLedger = TouchLedger(chain(side, lineCount)))
                val scored = MviDomainEvents.capture { reduce(state, tick()) }
                val points =
                    if (lineCount >= 5) {
                        3
                    } else if (lineCount >= 3) {
                        2
                    } else {
                        1
                    }
                assertEquals(if (side == PaddleSide.A) MviScore(points, 0) else MviScore(0, points), scored.value.score)
                assertEquals(emptyList(), scored.value.touchLedger.entries)
                val expected =
                    when (points) {
                        3 -> listOf(MviDomainEvent.HockeyGoalScored(side, lineCount, points))
                        2 -> listOf(MviDomainEvent.SuperGoalScored(side, lineCount + 1))
                        else -> emptyList()
                    }
                assertEquals(expected, scored.events)
            }
        }
    }

    @Test
    fun `recorded settings and combination replay the exact live result and highlight`() {
        val side = PaddleSide.A
        val initial =
            goalState(side).copy(
                combo = config.copy(hockeyGoal = HockeyGoal(threshold = 6, points = 4)),
                touchLedger = TouchLedger(chain(side, 6)),
            )
        val actions =
            listOf(
                PassingPresetCatalog.powerPlay(side, initial, 0),
                GameAction.TogglePause,
                tick(),
            )
        val live = MviDomainEvents.capture { actions.fold(initial, ::reduce) }
        val replay = record(initial, actions)
        val result = HeadlessReplayImporter().import(ReplayFile.parseFrom(replay.toByteArray()))
        assertEquals(listOf(MviDomainEvent.HockeyGoalScored(side, 6, 4)), result.comboHighlights)
        assertEquals(4, result.finalState.score.playerA)
        assertEquals(MviGameStateEncoder.hashOf(live.value), MviGameStateEncoder.hashOf(result.finalState))
        assertEquals(actions.size, replay.intentsCount)
        assertTrue(replay.intentsList.first().hasApplyCombination())

        val historical = initial.copy(combo = initial.combo.copy(hockeyGoal = null))
        val historicalReplay = record(historical, actions)
        assertFalse(historicalReplay.startingState.combo.hasHockeyGoal())
        val older = HeadlessReplayImporter().import(historicalReplay)
        assertEquals(2, older.finalState.score.playerA)
        assertEquals(
            MviGameStateEncoder.hashOf(actions.fold(historical, ::reduce)),
            MviGameStateEncoder.hashOf(older.finalState),
        )
    }

    @Test
    fun `both sides can score a real rally using all five preset lines but not four`() {
        for (side in PaddleSide.entries) {
            val incoming = returnState(side)
            val initial =
                incoming.copy(
                    combo = config,
                    touchLedger = TouchLedger(),
                    puck = incoming.puck.copy(vx = if (side == PaddleSide.A) -350.0 else 350.0),
                )
            val preset = PassingPresetCatalog.powerPlay(side, initial, 0)
            val five = runRally(initial.copy(lines = preset.lines))
            val four = runRally(initial.copy(lines = preset.lines.dropLast(1)))
            assertEquals(
                MviDomainEvent.HockeyGoalScored(side, 5, 3),
                five.filterIsInstance<MviDomainEvent.HockeyGoalScored>().singleOrNull(),
                "side=$side events=$five",
            )
            assertTrue(four.none { it is MviDomainEvent.HockeyGoalScored })
        }
    }

    private fun runRally(initial: MviGameState): List<MviDomainEvent> {
        var state = initial
        val events = mutableListOf<MviDomainEvent>()
        for (frame in 1..625) {
            val result = MviDomainEvents.capture { reduce(state, GameAction.Tick(0.016, frame * 16_000_000L)) }
            events += result.events
            state = result.value
            if (state.score != initial.score) break
        }
        return events
    }

    private fun evaluate(
        entries: List<PuckTouch>,
        side: PaddleSide,
        elapsedNs: Long = WINDOW,
        settings: Combo = config,
    ): Int = ComboMechanics.hockeyGoalChainLength(TouchLedger(entries), side, elapsedNs, settings)

    private fun chain(
        side: PaddleSide,
        lines: Int,
    ): List<PuckTouch> =
        listOf(touch(TouchSource.PADDLE, side)) +
            (1..lines).map { touch(TouchSource.DRAWN_LINE, side, "line:$it", at = 1L) }

    private fun record(
        initial: MviGameState,
        actions: List<GameAction>,
    ): ReplayFile =
        ReplayFile.newBuilder()
            .setVersion("3")
            .setStartingState(ReplayConverter.stateToSnapshot(initial))
            .addAllIntents(actions.map { checkNotNull(ReplayConverter.toProto(GameIntent.Reliable(it))) })
            .build()

    private companion object {
        const val WINDOW = 10_000_000_000L
    }
}
