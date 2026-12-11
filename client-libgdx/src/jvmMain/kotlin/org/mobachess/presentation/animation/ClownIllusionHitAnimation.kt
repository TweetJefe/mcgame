package org.mobachess.presentation.animation

import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.MathUtils
import model.Position
import org.mobachess.render.BoardFigureLayout
import org.mobachess.render.BoardGeometry
import org.mobachess.render.Point

/** Удар и возврат меняют только экранную позу; обе фигуры остаются на подтверждённых клетках. */
data class ClownIllusionHitAnimation(val attackerId: Long, val illusionId: Long,
                                    val origin: Position, val square: Position) {
    fun attackerPose(age: Float, geometry: BoardGeometry): PiecePose {
        val at = age.coerceAtLeast(0f)
        val approach = smooth(at / STRIKE_SECONDS)
        val returning = smooth((at - RETURN_START) / RETURN_SECONDS)
        val distance = if (at < STRIKE_SECONDS) approach else 1f - returning
        val from = geometry.anchor(origin)
        val to = geometry.anchor(square)
        val ground = Point(MathUtils.lerp(from.x, to.x, distance), MathUtils.lerp(from.y, to.y, distance))
        val depth = MathUtils.lerp(BoardFigureLayout.depth(geometry.display(origin).row.toFloat()),
            BoardFigureLayout.depth(geometry.display(square).row.toFloat()), distance)
        val lift = if (at < STRIKE_SECONDS) 0f
            else 16f * smooth((at - STRIKE_SECONDS) / LIFT_SECONDS) * (1f - returning)
        return PiecePose(Point(ground.x, ground.y + lift * depth), ground, 0f, depth)
    }

    fun illusionOpacity(age: Float): Float = if (age >= STRIKE_SECONDS && age < REVEAL_SECONDS) 0f else 1f
    fun smokeAge(age: Float): Float = age - SMOKE_START

    companion object {
        const val EFFECT = "legacy.illusion_hit"
        const val PATH = "art/animations/clownganger/clownganger_illusion_capture.png"
        const val FRAMES = 16
        const val REVEAL_FRAME = 8
        const val STRIKE_SECONDS = .30f
        const val LIFT_SECONDS = .14f
        const val RETURN_SECONDS = .42f
        const val RETURN_START = STRIKE_SECONDS + LIFT_SECONDS
        const val SMOKE_START = RETURN_START + RETURN_SECONDS
        const val SMOKE_SECONDS = 1.28f
        const val REVEAL_SECONDS = SMOKE_START + (REVEAL_FRAME - 1f) / FRAMES * SMOKE_SECONDS
        const val DURATION = SMOKE_START + SMOKE_SECONDS

        private fun smooth(progress: Float) = Interpolation.smoother.apply(progress.coerceIn(0f, 1f))
    }
}
