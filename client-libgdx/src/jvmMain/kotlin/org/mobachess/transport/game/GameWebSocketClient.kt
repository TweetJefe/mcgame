package org.mobachess.transport.game

import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.time.Duration
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletionStage
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

interface OnlineGameTransport : AutoCloseable {
    fun connect(url: String, onOpen: () -> Unit)
    fun send(message: String)
    fun close(finalMessage: String?)
}

/** Ограниченные очередь и время записи: зависший сервер не удерживает UI и память. */
class GameWebSocketClient(private val onMessage: (GameServerMessage) -> Unit, private val onError: (String) -> Unit) : OnlineGameTransport {
    private val lifecycle = Any()
    private val worker = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(64),
        { runnable -> Thread(runnable, "game-wss-send").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy())
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
    @Volatile private var socket: WebSocket? = null
    @Volatile private var closed = false
    override fun connect(url: String, onOpen: () -> Unit) {
        require(URI(url).scheme == "wss") { "Online play requires wss://" }
        client.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10)).buildAsync(URI(url), object : WebSocket.Listener {
            private val text = StringBuilder()
            override fun onOpen(webSocket: WebSocket) {
                synchronized(lifecycle) {
                    if (closed) { webSocket.abort(); client.shutdownNow(); return }
                    socket = webSocket
                }
                webSocket.request(1); onOpen()
            }
            override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                if (closed) return null
                text.append(data)
                if (text.length > 1_048_576) { fail("Message exceeds limit"); return null }
                if (last) {
                    try { onMessage(GameProtocol.decode(text.toString())) }
                    catch (error: Exception) { fail("Invalid server message: ${error.message}") }
                    text.setLength(0)
                }
                if (!closed) webSocket.request(1)
                return null
            }
            override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String): CompletionStage<*>? {
                fail("Connection closed ($statusCode): $reason"); return null
            }
            override fun onError(webSocket: WebSocket, error: Throwable) { fail(error.message ?: "WebSocket error") }
        }).whenComplete { _, error -> if (error != null) fail(error.message ?: "Connection failed") }
    }
    override fun send(message: String) {
        var rejected = false
        synchronized(lifecycle) {
            if (closed) return
            try {
                worker.execute {
                    if (!closed) try { checkNotNull(socket) { "Not connected" }.sendText(message, true).get(10, TimeUnit.SECONDS) }
                    catch (error: Exception) { fail(error.message ?: "Send failed or timed out") }
                }
            } catch (_: RejectedExecutionException) { rejected = true }
        }
        if (rejected) fail("Outgoing queue limit reached; disconnected")
    }
    private fun fail(reason: String) {
        synchronized(lifecycle) {
            if (closed) return
            closed = true; socket?.abort(); worker.shutdownNow(); client.shutdownNow()
        }
        onError(reason)
    }
    override fun close() = close(null)
    override fun close(finalMessage: String?) {
        synchronized(lifecycle) {
            if (closed) return
            closed = true
            // При выходе старые команды не должны задерживать QueueLeave и освобождение соединения.
            worker.queue.clear()
            worker.execute {
                try {
                    finalMessage?.let { socket?.sendText(it, true)?.get(2, TimeUnit.SECONDS) }
                    socket?.sendClose(WebSocket.NORMAL_CLOSURE, "Client leaving")?.get(2, TimeUnit.SECONDS)
                } catch (_: Exception) {
                    // Разрыв не требует подтверждения от сервера для освобождения UI.
                } finally { socket?.abort(); client.shutdownNow() }
            }
            worker.shutdown()
        }
    }
}
