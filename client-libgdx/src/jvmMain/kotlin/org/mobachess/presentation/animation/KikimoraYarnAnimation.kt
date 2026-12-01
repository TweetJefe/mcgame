package org.mobachess.presentation.animation

import game.heroes.kikimora.KikimoraAbility
import game.history.GameEvent
import game.state.GameSnapshot
import model.Position

data class YarnLeg(val from: Position, val square: Position, val targetId: Long, val delay: Float) {
    fun flight(age: Float): Float = ((age - delay) / FLIGHT).coerceIn(0f, 1f)
    fun wrapping(age: Float): Float = ((age - delay - FLIGHT) / WRAP).coerceIn(0f, 1f)
    fun opacity(age: Float): Float = ((delay + DURATION - age) / .25f).coerceIn(0f, 1f)
    companion object {
        const val PATH = "art/animations/kikimora/kiki_skill_sprite.png"
        const val FLIGHT = .32f
        const val WRAP = .6f
        const val DURATION = FLIGHT + WRAP + .65f
    }
}

data class PlayingYarn(val legs: List<YarnLeg>, val age: Float = 0f)

/** Цели берутся из подтверждённых оглушений; геометрия способности здесь не повторяется. */
class KikimoraYarnTimeline {
    private var source: Any? = null
    private var previous: GameSnapshot? = null
    var active: List<PlayingYarn> = emptyList()
        private set

    fun update(session: Any, state: GameSnapshot, delta: Float) {
        val before = previous
        if (source !== session || before == null || state.events().size < before.events().size) {
            source = session; previous = state; active = emptyList(); return
        }
        active = active.map { it.copy(age = it.age + delta.coerceAtLeast(0f)) }
            .filter { playing -> playing.legs.any { playing.age < it.delay + YarnLeg.DURATION } } +
            state.events().drop(before.events().size).mapNotNull { event ->
                if (!event.isAbility(KikimoraAbility.YARN)) return@mapNotNull null
                var from = event.from() ?: return@mapNotNull null
                val hits = state.events().dropWhile { it.sequence() <= event.sequence() }
                    .takeWhile { it.kind() != GameEvent.Kind.ABILITY_USED }
                    .filter { it.legacyKind() == GameEvent.Kind.YARN_STUN && it.actorId() == event.actorId() }
                val legs = hits.mapIndexedNotNull { index, hit ->
                    val square = hit.to() ?: return@mapIndexedNotNull null
                    val id = hit.targetId() ?: return@mapIndexedNotNull null
                    YarnLeg(from, square, id, index * YarnLeg.FLIGHT).also { from = square }
                }
                legs.takeIf { it.isNotEmpty() }?.let(::PlayingYarn)
            }
        previous = state
    }
}
