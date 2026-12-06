package ru.rkhamatyarov.service.tunnel

import ru.rkhamatyarov.tunnel.TunnelRules
import ru.rkhamatyarov.tunnel.TunnelSide
import ru.rkhamatyarov.tunnel.TunnelStateEncoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TunnelMatchTest {
    @Test
    fun `whole steps are capped and fractional time survives`() {
        val match = TunnelMatch(isHuman = { true })
        val initial = match.state
        match.advance(STEP - 1)
        assertEquals(initial, match.state)
        match.advance(1)
        repeat(3) { match.advance(3 * STEP) }
        assertEquals(10L, match.state.step)
        match.advance(100 * STEP)
        assertEquals(14L, match.state.step)
        match.advance(0)
        assertEquals(14L, match.state.step)
    }

    @Test
    fun `paddle targets clamp and movement is bounded in each axis`() {
        val match = TunnelMatch(isHuman = { true })
        val before = match.state.paddleA.position
        match.target(TunnelSide.A, Long.MIN_VALUE, Long.MAX_VALUE)
        match.advance(STEP)
        val state = match.state
        assertEquals(0L, state.paddleA.target.x.raw)
        assertEquals(state.rules.height, state.paddleA.target.y)
        assertEquals(before.x.raw - state.rules.paddleTravelPerStep.raw, state.paddleA.position.x.raw)
        assertEquals(before.y.raw + state.rules.paddleTravelPerStep.raw, state.paddleA.position.y.raw)
    }

    @Test
    fun `bot matches and live playback hash identically across wake up patterns`() {
        val frequent = TunnelMatch(isHuman = { false })
        val sparse = TunnelMatch(isHuman = { false })
        val liveHashes =
            List(400) {
                frequent.advance(STEP)
                TunnelStateEncoder.hashOf(frequent.state)
            }
        repeat(100) { sparse.advance(4 * STEP) }
        assertEquals(TunnelStateEncoder.hashOf(frequent.state), TunnelStateEncoder.hashOf(sparse.state))
        val bytes = assertNotNull(sparse.tapeBytes())
        val replayHashes = replayLiveTunnel(bytes).drop(1).map(TunnelStateEncoder::hashOf).toList()
        assertEquals(liveHashes, replayHashes)
        sparse.advance(STEP)
        assertEquals(sparse.state, replayLiveTunnel(assertNotNull(sparse.tapeBytes())).last())
    }

    @Test
    fun `recording failure disables replay without changing the state`() {
        val limited = TunnelMatch(isHuman = { true }, tape = LiveTunnelTape(maxBytes = 1))
        val regular = TunnelMatch(isHuman = { true })
        listOf(limited, regular).forEach {
            it.requestServe()
            it.advance(4 * STEP)
        }
        assertNull(limited.tapeBytes())
        assertNotNull(regular.tapeBytes())
        limited.advance(STEP)
        regular.advance(STEP)
        assertEquals(regular.state, limited.state)
    }

    companion object {
        private const val STEP = TunnelRules.DEFAULT_STEP_NS
    }
}
