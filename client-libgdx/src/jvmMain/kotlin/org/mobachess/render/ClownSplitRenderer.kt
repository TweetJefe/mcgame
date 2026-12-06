package org.mobachess.render

import game.heroes.clownganger.ClowngangerAbility
import game.history.GameEvent
import game.state.GameSnapshot
import game.state.PieceState
import model.Position
import org.mobachess.presentation.animation.PiecePose
import kotlin.math.PI
import kotlin.math.sin

/** Оба тела стартуют одновременно; анимация не раскрывает их личности сопернику. */
class ClownSplitRenderer {
    private data class Split(val original: Long, val illusion: Long, val from: Position,
                             val originalTo: Position, val illusionTo: Position, val victim: PieceState?, val age: Float = 0f)
    private var source: Any? = null
    private var previous: GameSnapshot? = null
    private var active = emptyList<Split>()

    fun update(session: Any, snapshot: GameSnapshot, delta: Float) {
        val before = previous
        if (source !== session || before == null || snapshot.events().size < before.events().size) active = emptyList()
        else {
            val events = snapshot.events().drop(before.events().size)
            active = active.map { it.copy(age = it.age + delta.coerceAtLeast(0f)) }.filter { it.age < DURATION } +
                events.filter { it.isAbility(ClowngangerAbility.ILLUSION) }.mapNotNull { cast ->
                    val move = events.firstOrNull { it.sequence() == cast.sequence() + 1 && it.legacyKind() == GameEvent.Kind.MOVE
                        && it.actorId() == cast.actorId() && it.turn() == cast.turn() } ?: return@mapNotNull null
                    Split(cast.actorId(), cast.targetId(), cast.from(), move.to(), cast.to(),
                        move.targetId()?.let { before.pieces()[it] })
                }
        }
        source = session
        previous = snapshot
    }

    fun retainedPieces(): List<PieceState> = active.filter { it.age < DURATION }.mapNotNull { it.victim }.distinctBy { it.id() }

    fun pose(id: Long, geometry: BoardGeometry): PiecePose? {
        val split = active.lastOrNull { it.original == id || it.illusion == id } ?: return null
        val destination = if (id == split.original) split.originalTo else split.illusionTo
        return pose(split.from, destination, split.age, geometry)
    }

    fun pose(origin: Position, destination: Position, age: Float, geometry: BoardGeometry): PiecePose {
        val t = (age / DURATION).coerceIn(0f, 1f)
        val smooth = t * t * t * (t * (t * 6f - 15f) + 10f)
        val from = geometry.display(origin)
        val to = geometry.display(destination)
        val row = from.row + (to.row - from.row) * smooth
        val column = from.column + (to.column - from.column) * smooth
        val ground = geometry.point(column + .5f, row + .26f)
        val depth = 1f - row * .027f
        return PiecePose(Point(ground.x, ground.y + sin(t * PI).toFloat() * 32f * depth), ground, 0f, depth)
    }

    companion object { const val DURATION = .85f }
}
