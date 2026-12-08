package ru.rkhamatyarov.service.tunnel

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.jboss.logging.Logger
import ru.rkhamatyarov.tunnel.TunnelInput
import ru.rkhamatyarov.tunnel.TunnelMath
import ru.rkhamatyarov.tunnel.TunnelPaddle
import ru.rkhamatyarov.tunnel.TunnelRules
import ru.rkhamatyarov.tunnel.TunnelScalar
import ru.rkhamatyarov.tunnel.TunnelSide
import ru.rkhamatyarov.tunnel.TunnelState
import ru.rkhamatyarov.tunnel.TunnelVector2
import ru.rkhamatyarov.tunnel.TunnelVector3
import ru.rkhamatyarov.tunnel.reduceTunnel

internal class TunnelMatch(
    private val isHuman: (TunnelSide) -> Boolean,
    tape: LiveTunnelTape = LiveTunnelTape(),
) {
    private val log = Logger.getLogger(javaClass)
    private val changes =
        MutableSharedFlow<TunnelState>(
            extraBufferCapacity = 8,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    private val targets = mutableMapOf<TunnelSide, TunnelInput.PaddleTarget>()
    private var recorder: LiveTunnelTape? = tape
    private var remainder = 0L
    private var serveRequested = false
    private var resetRequested = false
    private var closed = false
    val frames = changes.asSharedFlow()

    @Volatile
    var state = liveTunnelInitialState()
        private set

    @Synchronized
    fun target(
        side: TunnelSide,
        x: Long,
        y: Long,
    ) {
        val rules = state.rules
        val point =
            TunnelVector2(
                TunnelScalar(x.coerceIn(0, rules.width.raw)),
                TunnelScalar(y.coerceIn(0, rules.height.raw)),
            )
        targets[side] = TunnelInput.PaddleTarget(side, point)
    }

    @Synchronized
    fun requestServe() {
        serveRequested = true
    }

    @Synchronized
    fun requestReset() {
        resetRequested = true
        serveRequested = false
        targets.clear()
    }

    @Synchronized
    fun advance(elapsedNs: Long) {
        require(elapsedNs >= 0)
        if (closed) return
        val stepNs = state.rules.stepDurationNs
        val fraction = remainder + elapsedNs % stepNs
        val due = (elapsedNs / stepNs + fraction / stepNs).coerceAtMost(4).toInt()
        remainder = fraction % stepNs
        repeat(due) { step() }
    }

    private fun step() {
        val before = state
        val inputs =
            buildList {
                if (resetRequested) {
                    add(TunnelInput.Reset)
                    TunnelSide.entries.forEach { add(TunnelInput.PaddleTarget(it, before.rules.center())) }
                }
                if (!resetRequested && before.readyToServe() && (serveRequested || TunnelSide.entries.none(isHuman))) {
                    val towardB = if (before.step == 0L) true else before.puck.position.z <= before.rules.centerDepth()
                    val velocity =
                        TunnelVector3(
                            TunnelMath.fromInt(2),
                            TunnelMath.fromInt(1),
                            TunnelMath.fromInt(if (towardB) 5 else -5),
                        )
                    add(TunnelInput.Serve(velocity))
                }
                TunnelSide.entries.forEach { side ->
                    val paddle = if (side == TunnelSide.A) before.paddleA else before.paddleB
                    val useBot = !resetRequested && !isHuman(side)
                    val target = targets[side] ?: if (useBot) botTarget(before, side) else null
                    if (target != null && (resetRequested || target.position != paddle.target)) add(target)
                }
            }
        targets.clear()
        serveRequested = false
        resetRequested = false
        val next = reduceTunnel(before, inputs, before.rules)
        state = next
        record { tape -> inputs.forEach { tape.append(it.toRecord(next.step)) } }
        if (before.puck != next.puck ||
            before.paddleA.position != next.paddleA.position ||
            before.paddleB.position != next.paddleB.position ||
            before.scoreA != next.scoreA ||
            before.scoreB != next.scoreB
        ) {
            changes.tryEmit(next)
        }
    }

    @Synchronized
    fun tapeBytes(): ByteArray? {
        var bytes: ByteArray? = null
        record {
            require(state.step <= MAX_REPLAY_STEPS) { "Tunnel replay duration limit reached" }
            bytes = it.snapshot(state.step)
        }
        return bytes
    }

    @Synchronized
    fun close() {
        closed = true
        record { it.close(state.step) }
        recorder = null
    }

    private inline fun record(write: (LiveTunnelTape) -> Unit) {
        val tape = recorder ?: return
        try {
            write(tape)
        } catch (failure: Exception) {
            recorder = null
            log.warn("Tunnel replay disabled after a recording failure", failure)
        }
    }

    private fun botTarget(
        state: TunnelState,
        side: TunnelSide,
    ): TunnelInput.PaddleTarget {
        val puck = state.puck
        val toward = if (side == TunnelSide.A) puck.velocity.z.raw < 0 else puck.velocity.z.raw > 0
        val position =
            if (toward) TunnelVector2(puck.position.x, puck.position.y) else state.rules.center()
        return TunnelInput.PaddleTarget(side, position)
    }

    companion object {
        private const val MAX_REPLAY_STEPS = 216_000L
    }
}

internal fun liveTunnelInitialState(): TunnelState {
    val state = TunnelState()
    val center = state.rules.center()
    val paddle = TunnelPaddle(center, center)
    return state.copy(paddleA = paddle, paddleB = paddle)
}

internal fun TunnelState.readyToServe(): Boolean =
    puck.velocity == TunnelVector3(TunnelScalar.ZERO, TunnelScalar.ZERO, TunnelScalar.ZERO)

private fun TunnelRules.center() = TunnelVector2(TunnelScalar(width.raw / 2), TunnelScalar(height.raw / 2))

private fun TunnelRules.centerDepth() = TunnelScalar(depth.raw / 2)
