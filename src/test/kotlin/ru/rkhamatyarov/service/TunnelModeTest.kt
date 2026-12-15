package ru.rkhamatyarov.service

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import ru.rkhamatyarov.proto.TapeRecord
import ru.rkhamatyarov.service.mvi.GameAction
import ru.rkhamatyarov.service.mvi.GameIntent
import ru.rkhamatyarov.service.mvi.PaddleSide
import ru.rkhamatyarov.tunnel.TunnelMath
import ru.rkhamatyarov.tunnel.TunnelRules
import ru.rkhamatyarov.tunnel.TunnelTapeReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TunnelModeTest {
    @TestFactory
    fun `switch gate distinguishes disabled fresh started paused reset and tunnel rooms`() =
        listOf(false, true).flatMap { enabled ->
            MatchCase.entries.flatMap { match ->
                listOf(false, true).map { reset ->
                    dynamicTest("enabled=$enabled match=$match reset=$reset") {
                        runTest {
                            val mode = if (match == MatchCase.TUNNEL) MatchMode.TUNNEL else MatchMode.TWO_D
                            if (!enabled && mode == MatchMode.TUNNEL) {
                                val failure =
                                    assertFailsWith<IllegalArgumentException> {
                                        GameRoom("matrix", scope = backgroundScope, initialMode = mode)
                                    }
                                assertEquals("TUNNEL_DISABLED", failure.message)
                                return@runTest
                            }
                            val room =
                                GameRoom(
                                    "matrix",
                                    scope = backgroundScope,
                                    tunnelEnabled = enabled,
                                    initialMode = mode,
                                )
                            match.actions.forEach { assertTrue(room.dispatch(GameIntent.Reliable(it))) }
                            runCurrent()
                            val previous = room.tunnel.value
                            val expected =
                                when {
                                    !enabled -> TunnelSwitchError.TUNNEL_DISABLED
                                    mode == MatchMode.TUNNEL -> TunnelSwitchError.ROOM_NOT_IDLE
                                    !reset && match.started -> TunnelSwitchError.ROOM_NOT_IDLE
                                    else -> null
                                }
                            assertEquals(expected, room.switchToTunnel(reset))
                            if (expected == null) {
                                assertEquals(MatchMode.TUNNEL, room.mode)
                                assertFreshTape(room)
                            } else {
                                assertEquals(mode, room.mode)
                                assertSame(previous, room.tunnel.value)
                            }
                        }
                    }
                }
            }
        }

    @Test
    fun `accepted resets run in order and allow a plain switch before the actor drains`() =
        runTest {
            val room = GameRoom("reset", scope = backgroundScope, tunnelEnabled = true)
            assertTrue(room.dispatch(GameIntent.Reliable(GameAction.TogglePause)))
            runCurrent()
            assertTrue(room.reliableState.value.paused)
            assertTrue(room.dispatch(GameIntent.Reliable(GameAction.Reset)))
            assertTrue(room.dispatch(GameIntent.Reliable(GameAction.Reset)))
            runCurrent()
            assertFalse(room.reliableState.value.paused)
            assertEquals(2, room.getReplayLog().count { it.action == GameAction.Reset })

            assertTrue(room.dispatch(GameIntent.Reliable(GameAction.MovePaddle(100.0, PaddleSide.B))))
            assertTrue(room.dispatch(GameIntent.Reliable(GameAction.Reset)))
            assertFalse(room.dispatch(GameIntent.Reliable(GameAction.Tick(0.016, 0))))
            assertNull(room.switchToTunnel())
            runCurrent()
            assertEquals(2, room.getReplayLog().count { it.action == GameAction.Reset })
            assertFreshTape(room)
        }

    @Test
    fun `explicit switch skips queued two dimensional intents`() =
        runTest {
            val room = GameRoom("queued", scope = backgroundScope, tunnelEnabled = true)
            room.registerHumanSide(PaddleSide.B)
            assertTrue(room.dispatch(GameIntent.Reliable(GameAction.MovePaddle(100.0, PaddleSide.B))))
            assertTrue(room.dispatch(GameIntent.Reliable(GameAction.Tick(0.016, 0))))
            assertEquals(TunnelSwitchError.ROOM_NOT_IDLE, room.switchToTunnel())
            assertNull(room.switchToTunnel(reset = true))
            runCurrent()
            assertEquals(emptyList(), room.getReplayLog())
            assertFreshTape(room)

            val match = assertNotNull(room.tunnel.value)
            match.advance(TunnelRules.DEFAULT_STEP_NS)
            assertEquals(1L, match.state.step)
            assertTrue(readTape(room).all { it.kind == TapeRecord.Kind.MARK })
        }

    @Test
    fun `explicit switch cannot reopen a closed room`() =
        runTest {
            val room = GameRoom("closed", tunnelEnabled = true)
            room.shutdown()
            assertEquals(TunnelSwitchError.ROOM_NOT_IDLE, room.switchToTunnel(reset = true))
            assertNull(room.tunnel.value)
        }

    @Test
    fun `mode defaults to two dimensions and switch needs the flag`() =
        runTest {
            val room = GameRoom("default", scope = backgroundScope)
            assertEquals(MatchMode.TWO_D, room.mode)
            assertEquals(TunnelSwitchError.TUNNEL_DISABLED, room.switchToTunnel())
        }

    @Test
    fun `starting a paused two dimensional match is not idle`() =
        runTest {
            val room = GameRoom("paused", scope = backgroundScope, tunnelEnabled = true)
            room.dispatch(GameIntent.Reliable(GameAction.TogglePause))
            runCurrent()
            assertEquals(TunnelSwitchError.ROOM_NOT_IDLE, room.switchToTunnel())
        }

    @Test
    fun `idle switch starts a new match and isolates the old reducer`() =
        runTest {
            val room = GameRoom("idle", scope = backgroundScope, tunnelEnabled = true)
            val initial = room.reliableState.value
            room.dispatch(GameIntent.Reliable(GameAction.Tick(0.016, 0)))
            runCurrent()
            assertNull(room.switchToTunnel())
            assertEquals(MatchMode.TUNNEL, room.mode)
            assertFalse(room.dispatch(GameIntent.Reliable(GameAction.Reset)))
            assertEquals(initial, room.reliableState.value)
            assertEquals(emptyList(), room.getReplayLog())
        }

    private fun assertFreshTape(room: GameRoom) {
        val state = assertNotNull(room.tunnel.value).state
        assertEquals(0L, state.step)
        assertEquals(0, state.scoreA)
        assertEquals(0, state.scoreB)
        assertTrue(readTape(room).all { it.kind == TapeRecord.Kind.MARK && it.step == 0L })
    }

    private fun readTape(room: GameRoom): List<TapeRecord> {
        val bytes = assertNotNull(room.tunnel.value?.tapeBytes())
        return TunnelTapeReader.read(
            bytes.inputStream(),
            setOf(TunnelRules.PHYSICS_VERSION),
            setOf(TunnelMath.SUBSTRATE_ID),
        ).records
    }

    private enum class MatchCase(
        val started: Boolean = false,
        vararg val actions: GameAction,
    ) {
        FRESH,
        STARTED(true, GameAction.MovePaddle(100.0, PaddleSide.B)),
        PAUSED(true, GameAction.TogglePause),
        RESET(false, GameAction.TogglePause, GameAction.Reset),
        TUNNEL,
    }
}
