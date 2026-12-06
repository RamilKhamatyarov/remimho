package ru.rkhamatyarov.service.tunnel

import com.google.protobuf.ByteString
import ru.rkhamatyarov.proto.PaddleTarget
import ru.rkhamatyarov.proto.Serve
import ru.rkhamatyarov.proto.TapeHeader
import ru.rkhamatyarov.proto.TapeRecord
import ru.rkhamatyarov.tunnel.TunnelInput
import ru.rkhamatyarov.tunnel.TunnelMath
import ru.rkhamatyarov.tunnel.TunnelSide
import ru.rkhamatyarov.tunnel.TunnelState
import ru.rkhamatyarov.tunnel.TunnelStateEncoder
import ru.rkhamatyarov.tunnel.TunnelTapeReader
import ru.rkhamatyarov.tunnel.TunnelTapeWriter
import ru.rkhamatyarov.tunnel.reduceTunnel
import ru.rkhamatyarov.tunnel.toTunnelInput
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

internal class LiveTunnelTape(
    maxBytes: Int = 2 * 1024 * 1024,
    switchedFromTwoD: Boolean = false,
) {
    private val bytes = BoundedTapeOutput(maxBytes)
    private val writer = TunnelTapeWriter(bytes, liveTapeHeader(liveTunnelInitialState(), switchedFromTwoD))

    fun append(record: TapeRecord) = writer.append(record)

    fun snapshot(step: Long): ByteArray {
        writer.mark(step)
        writer.flush()
        return bytes.toByteArray()
    }

    fun close(step: Long) {
        writer.mark(step)
        writer.close()
    }
}

private class BoundedTapeOutput(private val maxBytes: Int) : OutputStream() {
    private val bytes = ByteArrayOutputStream()

    fun toByteArray(): ByteArray = bytes.toByteArray()

    override fun write(value: Int) {
        reserve(1)
        bytes.write(value)
    }

    override fun write(
        source: ByteArray,
        offset: Int,
        length: Int,
    ) {
        reserve(length)
        bytes.write(source, offset, length)
    }

    private fun reserve(length: Int) {
        if (length > maxBytes - bytes.size()) throw IOException("Tunnel tape storage limit reached")
    }
}

private fun liveTapeHeader(
    initial: TunnelState,
    switchedFromTwoD: Boolean = false,
): TapeHeader {
    val rules = initial.rules

    val fingerprint = TunnelStateEncoder.hashOf(initial).toULong().toString(16)
    val origin = if (switchedFromTwoD) "switch-from-two-d" else "new-tunnel"
    return TapeHeader.newBuilder()
        .setFormatVersion(TunnelTapeWriter.FORMAT_VERSION)
        .setPhysicsVersion(rules.physicsVersion)
        .setSubstrateId(TunnelMath.SUBSTRATE_ID)
        .setStepDurationNs(rules.stepDurationNs)
        .setWidthRaw(rules.width.raw)
        .setHeightRaw(rules.height.raw)
        .setDepthRaw(rules.depth.raw)
        .setInitialState(ByteString.copyFromUtf8("$origin:$fingerprint"))
        .build()
}

internal fun replayLiveTunnel(bytes: ByteArray): Sequence<TunnelState> {
    val initial = liveTunnelInitialState()
    val header = liveTapeHeader(initial)
    val tape = TunnelTapeReader.read(bytes.inputStream(), setOf(header.physicsVersion), setOf(header.substrateId))
    require(tape.header == header || tape.header == liveTapeHeader(initial, switchedFromTwoD = true)) {
        "Unsupported live tunnel tape identity"
    }
    val inputs = tape.records.filter { it.kind != TapeRecord.Kind.MARK }.groupBy { it.step }
    val lastStep = tape.records.lastOrNull()?.step ?: 0L
    return sequence {
        var state = initial
        yield(state)
        for (step in 1..lastStep) {
            state = reduceTunnel(state, inputs[step].orEmpty().map(TapeRecord::toTunnelInput), initial.rules)
            yield(state)
        }
    }
}

internal fun TunnelInput.toRecord(step: Long): TapeRecord {
    val record = TapeRecord.newBuilder().setStep(step)
    return when (this) {
        is TunnelInput.PaddleTarget ->
            record
                .setKind(TapeRecord.Kind.PADDLE_TARGET)
                .setPaddleTarget(
                    PaddleTarget.newBuilder()
                        .setSide(if (side == TunnelSide.A) PaddleTarget.Side.A else PaddleTarget.Side.B)
                        .setXRaw(position.x.raw)
                        .setYRaw(position.y.raw),
                )
        is TunnelInput.Serve ->
            record
                .setKind(TapeRecord.Kind.SERVE)
                .setServe(Serve.newBuilder().setVxRaw(velocity.x.raw).setVyRaw(velocity.y.raw).setVzRaw(velocity.z.raw))
        TunnelInput.Reset -> record.setKind(TapeRecord.Kind.RESET)
    }.build()
}
