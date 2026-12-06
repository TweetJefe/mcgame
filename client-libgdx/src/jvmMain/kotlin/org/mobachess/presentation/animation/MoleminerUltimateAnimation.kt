package org.mobachess.presentation.animation

import game.heroes.moleminer.MoleminerAbility
import game.state.GameSnapshot
import game.state.PieceState
import model.Position

object MoleminerUltimateArt {
    const val JUMP_PATH = "art/animations/moleminer/moleminer_ult_sprite.png"
    const val EXPLOSION_PATH = "art/animations/moleminer/moleminer_ult_explosion_sprite.png"
    const val TAKEOFF = .12f
    const val FLIGHT = .55f
    const val IMPACT = TAKEOFF + FLIGHT
    const val EXPLOSION = 1f
    const val DURATION = IMPACT + EXPLOSION
}

data class MoleminerUltimateVisual(
    val actor: PieceState,
    val origin: Position,
    val target: Position,
    val victim: PieceState?,
    val age: Float = 0f
) {
    val flightProgress: Float get() = ((age - MoleminerUltimateArt.TAKEOFF) / MoleminerUltimateArt.FLIGHT).coerceIn(0f, 1f)
    fun retainedPieces(): List<PieceState> = buildList {
        if (age < MoleminerUltimateArt.TAKEOFF) add(actor.placed(origin, actor.type()))
        if (age < MoleminerUltimateArt.IMPACT && victim != null) add(victim.placed(target, victim.type()))
    }
}

/** Подготовка, полёт и взрыв — только представление уже подтверждённого действия. */
class MoleminerUltimateTimeline {
    private var source: Any? = null
    private var previous: GameSnapshot? = null
    var active: List<MoleminerUltimateVisual> = emptyList()
        private set

    fun retainedPieces(): List<PieceState> = active.flatMap { it.retainedPieces() }.distinctBy { it.id() }

    fun update(session: Any, state: GameSnapshot, delta: Float) {
        val before = previous
        if (source !== session || before == null || state.events().size < before.events().size) {
            source = session
            previous = state
            active = emptyList()
            return
        }
        active = active.map { it.copy(age = it.age + delta.coerceAtLeast(0f)) }
            .filter { it.age < MoleminerUltimateArt.DURATION } +
            state.events().drop(before.events().size).mapNotNull { event ->
                if (!event.isAbility(MoleminerAbility.DETONATE)) return@mapNotNull null
                val id = event.actorId() ?: return@mapNotNull null
                val actor = before.pieces()[id] ?: return@mapNotNull null
                val origin = event.from() ?: return@mapNotNull null
                val target = event.to() ?: return@mapNotNull null
                val victim = before.pieceAt(target)?.takeIf { it.id() != id && state.pieces()[it.id()]?.isRemoved == true }
                MoleminerUltimateVisual(actor, origin, target, victim)
            }
        previous = state
    }
}
