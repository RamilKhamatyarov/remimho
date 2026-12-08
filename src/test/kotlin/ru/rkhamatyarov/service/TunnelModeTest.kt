package ru.rkhamatyarov.service

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import ru.rkhamatyarov.service.mvi.GameAction
import ru.rkhamatyarov.service.mvi.GameIntent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class TunnelModeTest {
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
}
