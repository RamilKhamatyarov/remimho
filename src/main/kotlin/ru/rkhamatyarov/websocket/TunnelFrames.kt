package ru.rkhamatyarov.websocket

import ru.rkhamatyarov.proto.TunnelSnapshot
import ru.rkhamatyarov.proto.TunnelStateDelta
import ru.rkhamatyarov.service.tunnel.readyToServe
import ru.rkhamatyarov.tunnel.TunnelState

internal object TunnelFrames {
    fun snapshot(
        state: TunnelState,
        replay: Boolean = false,
    ): ByteArray =
        byteArrayOf(0, if (replay) 3 else 1) +
            TunnelSnapshot.newBuilder()
                .setMotion(motion(state))
                .setWidth(state.rules.width.raw)
                .setHeight(state.rules.height.raw)
                .setDepth(state.rules.depth.raw)
                .setPaddleHalfWidth(state.rules.paddleHalfWidth.raw)
                .setPaddleHalfHeight(state.rules.paddleHalfHeight.raw)
                .setPuckRadius(state.puck.radius.raw)
                .build().toByteArray()

    fun delta(state: TunnelState): ByteArray = byteArrayOf(0, 2) + motion(state).toByteArray()

    private fun motion(state: TunnelState): TunnelStateDelta =
        TunnelStateDelta.newBuilder()
            .setStep(state.step)
            .setPuckX(state.puck.position.x.raw)
            .setPuckY(state.puck.position.y.raw)
            .setPuckZ(state.puck.position.z.raw)
            .setPaddleAx(state.paddleA.position.x.raw)
            .setPaddleAy(state.paddleA.position.y.raw)
            .setPaddleBx(state.paddleB.position.x.raw)
            .setPaddleBy(state.paddleB.position.y.raw)
            .setVx(state.puck.velocity.x.raw)
            .setVy(state.puck.velocity.y.raw)
            .setVz(state.puck.velocity.z.raw)
            .setSpinX(state.puck.spin.x.raw)
            .setSpinY(state.puck.spin.y.raw)
            .setScoreA(state.scoreA)
            .setScoreB(state.scoreB)
            .setReadyToServe(state.readyToServe())
            .build()
}
