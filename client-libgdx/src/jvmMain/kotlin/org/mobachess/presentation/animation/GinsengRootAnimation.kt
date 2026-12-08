package org.mobachess.presentation.animation

import org.mobachess.match.state.ClientGameState

/** Confirmed item consumption only; initial/reconnect history never starts effects. */
class GinsengRootAnimation {
    data class Playing(val pieceId: Int, var age: Float = 0f)
    private val playing = mutableListOf<Playing>()
    val active: List<Playing> get() = java.util.List.copyOf(playing)
    private var primed = false
    private var matchId: String? = null
    private var version = -1L
    private var highWater = -1L

    fun reset() { primed = false; playing.clear() }

    fun accept(before: ClientGameState?, after: ClientGameState) {
        if (!primed || matchId != after.matchId) {
            matchId = after.matchId; version = after.version
            highWater = after.events.maxOfOrNull { it.id } ?: -1
            playing.clear(); primed = true; return
        }
        if (after.version <= version) return
        val visibleIds = after.pieces.map { it.id }.toSet()
        playing.removeAll { it.pieceId !in visibleIds }
        after.events.filter { it.id > highWater && it.effectType == EFFECT }.sortedBy { it.id }.forEach { event ->
            val id = event.actorId ?: return@forEach
            if (id !in visibleIds) return@forEach
            playing.removeAll { it.pieceId == id }
            playing.add(Playing(id))
        }
        highWater = maxOf(highWater, after.events.maxOfOrNull { it.id } ?: -1)
        version = after.version
    }

    fun update(delta: Float) {
        playing.forEach { it.age += delta.coerceAtLeast(0f) }
        playing.removeAll { it.age >= DURATION }
    }

    companion object {
        const val EFFECT = "items.ginseng_root_used"
        const val PATH = "art/environments/env_animations/ginseng's_root_animation.png"
        const val DURATION = 1.2f
    }
}
