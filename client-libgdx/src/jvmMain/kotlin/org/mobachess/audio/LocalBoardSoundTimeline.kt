package org.mobachess.audio

import game.history.GameEvent
import game.state.GameSnapshot
import org.mobachess.presentation.KingThreatNotice

/** Локальный экран ставит фигуру сразу, кроме возврата из перетаскивания. */
class LocalBoardSoundTimeline {
    private var source: Any? = null
    private var count = 0
    private var threat: KingThreatNotice? = null
    private var pending: BoardSound? = null
    private val actors = mutableSetOf<Long>()

    fun update(session: Any, state: GameSnapshot, notice: KingThreatNotice?, floating: (Long) -> Boolean): BoardSound? {
        if (source !== session || state.events().size < count) {
            source = session
            count = state.events().size
            threat = notice
            pending = null
            actors.clear()
            return null
        }
        val fresh = state.events().drop(count)
        val moves = fresh.filter { it.kind() == GameEvent.Kind.MOVE }
        actors += moves.mapNotNull { it.actorId() }
        val cue = when {
            notice?.mate == true && threat?.mate != true -> BoardSound.MATE
            notice != null && !notice.mate && (moves.isNotEmpty() || notice != threat) -> BoardSound.CHECK
            moves.isNotEmpty() -> BoardSound.MOVE
            else -> null
        }
        if (cue != null && (pending == null || cue.ordinal >= pending!!.ordinal)) pending = cue
        count = state.events().size
        threat = notice
        if (actors.any(floating)) return null
        val result = pending
        pending = null
        actors.clear()
        return result
    }
}
