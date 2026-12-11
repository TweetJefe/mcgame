package org.mobachess.presentation.animation

import org.mobachess.audio.BoardSound
import org.mobachess.match.state.ClientGameState

/** Звуки подтверждённых действий, привязанные к посадке видимой фигуры. */
class OnlineBoardSoundTimeline {
    private val landings = mutableMapOf<Long, BoardSound>()
    private var afterEffects: BoardSound? = null
    private var matchId: String? = null
    private var version = -1L

    fun reset() {
        landings.clear()
        afterEffects = null
        matchId = null
        version = -1L
    }

    fun accept(before: ClientGameState?, after: ClientGameState, movements: OnlineMoveTimeline) {
        if (matchId != after.matchId || before == null) {
            reset()
            matchId = after.matchId
            version = after.version
            return
        }
        if (after.version <= version) return
        version = after.version

        val queued = movements.queuedEventIds
        landings.keys.retainAll(queued)
        for (id in queued) landings.putIfAbsent(id, BoardSound.MOVE)

        val status = when {
            after.outcome.finished && !before.outcome.finished && after.outcome.reason == "CHECKMATE" -> BoardSound.MATE
            after.outcome.finished -> return
            after.checkedSides.any { it !in before.checkedSides } -> BoardSound.CHECK
            else -> return
        }
        // Расстановка в песочнице тоже меняет шах, но не является сыгранным действием.
        if (after.turnNumber == before.turnNumber && after.events.lastOrNull()?.id == before.events.lastOrNull()?.id &&
            status != BoardSound.MATE) return

        val lastMove = queued.maxOrNull()
        if (lastMove != null) {
            landings[lastMove] = stronger(landings[lastMove], status)
        } else {
            afterEffects = stronger(afterEffects, status)
        }
    }

    fun update(
        landed: List<OnlineMoveTimeline.Playing>,
        movements: OnlineMoveTimeline,
        visualsBusy: Boolean
    ): List<BoardSound> {
        if (landed.isEmpty() && afterEffects == null) return emptyList()
        return buildList {
            for (track in landed) track.eventId?.let { landings.remove(it) }?.let(::add)
            if (!visualsBusy && !movements.busy) {
                afterEffects?.let(::add)
                afterEffects = null
            }
        }
    }

    private fun stronger(previous: BoardSound?, status: BoardSound) =
        if (previous == BoardSound.MATE) previous else status
}
