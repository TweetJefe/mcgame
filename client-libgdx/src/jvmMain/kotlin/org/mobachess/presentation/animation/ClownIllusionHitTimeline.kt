package org.mobachess.presentation.animation

import game.history.GameEvent
import game.state.GameSnapshot
import org.mobachess.render.BoardGeometry

/** Локальный адаптер запускает эффект только для нового подтверждённого обычного взятия. */
class ClownIllusionHitTimeline {
    data class Playing(val animation: ClownIllusionHitAnimation, val age: Float = 0f)
    private var source: Any? = null
    private var previous: GameSnapshot? = null
    var active: List<Playing> = emptyList(); private set

    fun update(session: Any, snapshot: GameSnapshot, delta: Float) {
        val before = previous
        if (source !== session || before == null || snapshot.events().size < before.events().size) {
            source = session; previous = snapshot; active = emptyList(); return
        }
        active = active.map { it.copy(age = it.age + delta.coerceAtLeast(0f)) }.filter { playing ->
            playing.age < ClownIllusionHitAnimation.DURATION && valid(playing.animation, snapshot)
        }
        val events = snapshot.events().drop(before.events().size)
        events.filter { it.legacyKind() == GameEvent.Kind.ILLUSION_HIT }.forEach { hit ->
            val attacker = hit.actorId() ?: return@forEach
            val illusion = hit.targetId() ?: return@forEach
            val from = hit.from() ?: return@forEach
            val to = hit.to() ?: return@forEach
            if (from == to || before.pieces()[attacker]?.position() != from || events.none {
                it.legacyKind() == GameEvent.Kind.MOVE && it.sequence() < hit.sequence() &&
                    it.turn() == hit.turn() && it.actorId() == attacker && it.from() == from && it.to() == to
            }) return@forEach
            val animation = ClownIllusionHitAnimation(attacker, illusion, from, to)
            if (valid(animation, snapshot)) {
                active = active.filterNot { it.animation.attackerId == attacker || it.animation.illusionId == illusion } + Playing(animation)
            }
        }
        previous = snapshot
    }

    private fun valid(animation: ClownIllusionHitAnimation, state: GameSnapshot): Boolean =
        state.pieces()[animation.attackerId]?.position() == animation.origin &&
            state.pieces()[animation.illusionId]?.position() == animation.square

    fun pose(id: Long, geometry: BoardGeometry): PiecePose? =
        active.lastOrNull { it.animation.attackerId == id }?.let { it.animation.attackerPose(it.age, geometry) }

    fun isPlaying(id: Long): Boolean = active.any { it.animation.attackerId == id }

    fun opacity(id: Long): Float = active.lastOrNull { it.animation.illusionId == id }
        ?.let { it.animation.illusionOpacity(it.age) } ?: 1f
}
