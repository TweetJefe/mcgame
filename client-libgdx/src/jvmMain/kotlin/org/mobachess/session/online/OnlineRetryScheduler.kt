package org.mobachess.session.online

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Подменяемый планировщик позволяет проверять backoff без ожидания и OpenGL. */
fun interface OnlineRetryScheduler {
    fun schedule(delaySeconds: Long, action: () -> Unit): AutoCloseable
}
class BackgroundRetryScheduler : OnlineRetryScheduler, AutoCloseable {
    private val worker = Executors.newSingleThreadScheduledExecutor { runnable -> Thread(runnable, "game-reconnect").apply { isDaemon = true } }
    override fun schedule(delaySeconds: Long, action: () -> Unit): AutoCloseable {
        val future = worker.schedule(action, delaySeconds, TimeUnit.SECONDS)
        return AutoCloseable { future.cancel(false) }
    }
    override fun close() { worker.shutdownNow() }
}
class OnlineRetryPolicy {
    private var attempts = 0
    fun reset() { attempts = 0 }
    fun nextDelay(reason: String): Long? {
        if (listOf("(4400)", "(4401)", "(4409)", "Invalid server message", "ProtocolError").any(reason::contains)) return null
        if (attempts >= 5) return null
        return (1L shl attempts++).coerceAtMost(8)
    }
}
