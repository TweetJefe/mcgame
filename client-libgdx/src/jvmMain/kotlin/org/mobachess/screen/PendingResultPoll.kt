package org.mobachess.screen

/** Ограничивает только запуск запросов; HTTP-вызовы и ответы остаются асинхронными. */
internal class PendingResultPoll(private val startedNanos: Long) {
    var active = true; private set
    var attempts = 0; private set
    private var nextNanos = startedNanos + INTERVAL

    fun shouldRequest(nowNanos: Long, busy: Boolean, authenticated: Boolean): Boolean {
        if (!active) return false
        if (!authenticated || nowNanos - startedNanos >= TIMEOUT || attempts >= MAX_ATTEMPTS) {
            stop(); return false
        }
        if (busy || nowNanos < nextNanos) return false
        attempts++
        nextNanos = nowNanos + INTERVAL
        return true
    }
    fun stop() { active = false }
    companion object {
        const val MAX_ATTEMPTS = 10
        private const val INTERVAL = 2_000_000_000L
        private const val TIMEOUT = 30_000_000_000L
    }
}
