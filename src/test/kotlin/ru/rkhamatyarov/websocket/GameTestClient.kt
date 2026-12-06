package ru.rkhamatyarov.websocket

import ru.rkhamatyarov.proto.GameStateDelta
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.concurrent.BlockingQueue
import java.util.concurrent.CompletionStage
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.fail

internal class GameTestClient(
    uri: URI,
) {
    private val inbox: BlockingQueue<String> = LinkedBlockingQueue()
    private val snapshots: BlockingQueue<GameStateDelta> = LinkedBlockingQueue()
    private val tunnelFrames: BlockingQueue<ByteArray> = LinkedBlockingQueue()
    private val binary = ByteArrayOutputStream()
    private val buffer = StringBuilder()

    private val socket: WebSocket =
        HttpClient
            .newHttpClient()
            .newWebSocketBuilder()
            .buildAsync(
                uri,
                object : WebSocket.Listener {
                    override fun onOpen(webSocket: WebSocket) {
                        webSocket.request(1)
                    }

                    override fun onText(
                        webSocket: WebSocket,
                        data: CharSequence,
                        last: Boolean,
                    ): CompletionStage<*>? {
                        buffer.append(data)
                        if (last) {
                            inbox.add(buffer.toString())
                            buffer.setLength(0)
                        }
                        webSocket.request(1)
                        return null
                    }

                    override fun onBinary(
                        webSocket: WebSocket,
                        data: ByteBuffer,
                        last: Boolean,
                    ): CompletionStage<*>? {
                        val bytes = ByteArray(data.remaining())
                        data.get(bytes)
                        binary.write(bytes)
                        if (last) {
                            val packet = binary.toByteArray()
                            if (packet.firstOrNull() == 0.toByte()) {
                                tunnelFrames.add(packet)
                            } else {
                                snapshots.add(GameStateDelta.parseFrom(packet))
                            }
                            binary.reset()
                        }
                        webSocket.request(1)
                        return null
                    }
                },
            ).get(5, TimeUnit.SECONDS)

    fun send(text: String) {
        socket.sendText(text, true).get(5, TimeUnit.SECONDS)
    }

    fun poll(timeoutSeconds: Long): String? = inbox.poll(timeoutSeconds, TimeUnit.SECONDS)

    fun awaitTunnelFrame(): ByteArray = tunnelFrames.poll(5L, TimeUnit.SECONDS) ?: fail("Expected tunnel frame")

    fun awaitSnapshot(predicate: (GameStateDelta) -> Boolean): GameStateDelta {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (System.nanoTime() < deadline) {
            val snapshot = snapshots.poll(100, TimeUnit.MILLISECONDS) ?: continue
            if (predicate(snapshot)) return snapshot
        }
        fail("Expected matching game snapshot")
    }

    fun close() {
        socket.sendClose(WebSocket.NORMAL_CLOSURE, "test-complete").get(5, TimeUnit.SECONDS)
    }
}
