package org.mobachess.presentation.animation

import game.heroes.supernova.SupernovaDefinition
import game.heroes.supernova.SupernovaMechanic
import game.state.GameSnapshot
import model.Position
import org.mobachess.render.BoardGeometry

data class SupernovaPullVisual(val center: Position, val moves: List<SupernovaMechanic.Placement>,
                               val radius: Int, val age: Float = 0f) {
    val progress: Float get() = ((age - .3f) / 1f).coerceIn(0f, 1f).let { t ->
        t * t * t * (t * (t * 6f - 15f) + 10f)
    }
}

/** Позиции назначения берутся из результата движка, включая занятые соседние клетки. */
class SupernovaPullTimeline {
    private var session: Any? = null
    private var previous: GameSnapshot? = null
    var active = emptyList<SupernovaPullVisual>()
        private set

    fun update(source: Any, snapshot: GameSnapshot, delta: Float) {
        val before = previous
        if (session !== source || before == null || snapshot.events().size < before.events().size) active = emptyList()
        else {
            active = active.map { it.copy(age = it.age + delta.coerceAtLeast(0f)) }.filter { it.age < DURATION } +
                snapshot.events().drop(before.events().size).filter { it.isEffect(SupernovaMechanic.PULL) }.map {
                    SupernovaPullVisual(it.to(), SupernovaMechanic.PULL.type().cast(it.effect().data()).placements(),
                        snapshot.heroRules().get(SupernovaDefinition.INSTANCE).effectRadius())
                }
        }
        session = source
        previous = snapshot
    }

    fun pose(id: Long, destination: Position, geometry: BoardGeometry): PiecePose? {
        val playing = active.lastOrNull { it.moves.any { move -> move.id() == id && move.to() == destination } } ?: return null
        val move = playing.moves.first { it.id() == id }
        val t = playing.progress
        val from = geometry.display(move.from())
        val to = geometry.display(move.to())
        val row = from.row + (to.row - from.row) * t
        val column = from.column + (to.column - from.column) * t
        val anchor = when (t) {
            0f -> geometry.anchor(move.from())
            1f -> geometry.anchor(move.to())
            else -> geometry.point(column + .5f, row + .26f)
        }
        return PiecePose(anchor, anchor, 0f, 1f - row * .027f)
    }

    companion object { const val DURATION = 1.7f }
}
