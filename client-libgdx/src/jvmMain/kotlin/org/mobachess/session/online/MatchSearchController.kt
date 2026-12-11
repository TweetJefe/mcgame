package org.mobachess.session.online

enum class MatchSearchPhase { IDLE, CONNECTING, SEARCHING, RETRYING, FAILED, FOUND }

data class MatchSearchState(
    val phase: MatchSearchPhase = MatchSearchPhase.IDLE,
    val elapsedSeconds: Long = 0,
    val notice: String? = null
) {
    val active: Boolean get() = phase in setOf(MatchSearchPhase.CONNECTING, MatchSearchPhase.SEARCHING, MatchSearchPhase.RETRYING)
    val elapsed: String get() = "%d:%02d".format(elapsedSeconds / 60, elapsedSeconds % 60)
}

/** Очередь принадлежит приложению; экран меню лишь читает её состояние. Все вызовы — на UI-потоке. */
class MatchSearchController(
    private val createSession: () -> OnlineGameSession,
    private val nanoTime: () -> Long = System::nanoTime
) : AutoCloseable {
    private var session: OnlineGameSession? = null
    private var startedAt = 0L
    private var failure: MatchSearchState? = null

    val state: MatchSearchState
        get() {
            failure?.let { return it }
            val current = session ?: return MatchSearchState()
            val phase = when {
                current.currentMatchId != null -> MatchSearchPhase.FOUND
                current.connectionPhase == OnlineConnectionPhase.FAILED -> MatchSearchPhase.FAILED
                current.connectionPhase == OnlineConnectionPhase.CONNECTED -> MatchSearchPhase.SEARCHING
                current.connectionPhase == OnlineConnectionPhase.RETRYING -> MatchSearchPhase.RETRYING
                else -> MatchSearchPhase.CONNECTING
            }
            return MatchSearchState(phase, ((nanoTime() - startedAt) / 1_000_000_000L).coerceAtLeast(0),
                if (phase == MatchSearchPhase.FAILED) failureNotice(current.status) else null)
        }

    fun start() {
        if (session?.connectionPhase == OnlineConnectionPhase.FAILED) cancel()
        if (session != null) return
        failure = null
        startedAt = nanoTime()
        session = createSession().also { it.connect() }
    }

    /** После назначения матча отмена очереди уже невозможна: сессию должен забрать игровой экран. */
    fun cancel(): Boolean {
        if (session?.currentMatchId != null) return false
        session?.close()
        session = null
        failure = null
        return true
    }

    /** Передаёт владение ровно один раз, не переподключая сессию и не сбрасывая серверные часы. */
    fun takeFoundSession(): OnlineGameSession? {
        val current = session ?: return null
        if (current.currentMatchId != null) {
            session = null
            failure = null
            return current
        }
        if (current.connectionPhase == OnlineConnectionPhase.FAILED) {
            failure = state
            current.close()
            session = null
        }
        return null
    }

    override fun close() {
        session?.close()
        session = null
        failure = null
    }

    private fun failureNotice(status: String): String = when {
        status.startsWith("ProtocolError:") -> "Не удалось подключиться"
        status.startsWith("Ошибка игрового сервера:") -> "Сервер отклонил поиск"
        status.contains("Автовосстановление остановлено") -> "Связь потеряна · повторите поиск"
        else -> status
    }
}
