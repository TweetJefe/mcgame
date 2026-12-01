package org.mobachess.presentation.animation

import game.history.GameEvent
import game.state.GameSnapshot
import model.Position
import org.mobachess.render.BoardGeometry
import org.mobachess.render.Point
import kotlin.math.PI
import kotlin.math.sin

/** Выброс из трясины заканчивается на фактической клетке взятия. */
class BolotnikEmergeAnimationFactory : AbilityAnimationFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): PieceAnimation? {
        if (event.legacyKind() != GameEvent.Kind.BOG_CAPTURE) return null
        val id = event.actorId() ?: return null
        val square = event.to() ?: return null
        if (after.pieces()[id]?.position() != square) return null
        return Emerge(id, square)
    }

    private class Emerge(override val pieceId: Long, override val destination: Position) : PieceAnimation {
        override val duration = 1.15f

        override fun pose(age: Float, geometry: BoardGeometry): PiecePose {
            val t = (age / duration).coerceIn(0f, 1f)
            val depth = 1f - geometry.display(destination).row * .027f
            val ground = geometry.anchor(destination)
            val height = if (t < .4f) {
                val rise = t / .4f
                // Резкий выброс с замедлением на вершине.
                -75f + 140f * (1f - (1f - rise) * (1f - rise))
            } else {
                val fall = (t - .4f) / .6f
                65f * (1f - fall * fall * (3f - 2f * fall))
            }
            return PiecePose(Point(ground.x, ground.y + height * depth), ground,
                sin(t * PI).toFloat() * -12f, depth, clipBelowGround = true)
        }
    }
}
