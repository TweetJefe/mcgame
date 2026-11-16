package org.mobachess.presentation.animation

import com.badlogic.gdx.math.Interpolation
import game.heroes.strix.StrixMechanic
import game.history.GameEvent
import game.state.GameSnapshot
import model.Position
import org.mobachess.render.BoardGeometry

/** Геометрия берётся из подтверждённого события возврата, включая скопированный скилл. */
data class StrixRewindVisualPlan(val pieceId: Long, val from: Position, val to: Position) {
    companion object {
        fun from(event: GameEvent): StrixRewindVisualPlan? {
            if (!event.isEffect(StrixMechanic.REWOUND)) return null
            val rewind = StrixMechanic.REWOUND.type().cast(event.effect().data())
            return if (rewind.from() != rewind.to())
                StrixRewindVisualPlan(rewind.target(), rewind.from(), rewind.to()) else null
        }
    }
}

object StrixRewindVisuals {
    const val PATH = "art/animations/strix/skill_sprite.png"
    const val FRAME_COUNT = 16
    const val DURATION = 1.25f
    const val TRANSFER_FRAME = 10
    const val FADE_SECONDS = 2f * DURATION / FRAME_COUNT
    const val TRANSFER_SECONDS = (TRANSFER_FRAME - 1f) * DURATION / FRAME_COUNT
}

/** Фигура не летит между клетками: два неподвижных образа плавно меняют прозрачность. */
class StrixRewindAnimation(private val plan: StrixRewindVisualPlan) : PieceAnimation {
    override val pieceId = plan.pieceId
    override val destination = plan.to
    override val duration = StrixRewindVisuals.DURATION

    override fun poses(age: Float, geometry: BoardGeometry): List<PiecePose> {
        val progress = ((age - StrixRewindVisuals.TRANSFER_SECONDS) / StrixRewindVisuals.FADE_SECONDS)
            .coerceIn(0f, 1f)
        val opacity = Interpolation.smooth.apply(progress)
        fun at(square: Position, alpha: Float): PiecePose {
            val anchor = geometry.anchor(square)
            return PiecePose(anchor, anchor, 0f, 1f - geometry.display(square).row * .027f, alpha)
        }
        return listOf(at(plan.from, 1f - opacity), at(plan.to, opacity))
    }

    override fun pose(age: Float, geometry: BoardGeometry): PiecePose = poses(age, geometry).maxBy { it.opacity }
}

class StrixRewindAnimationFactory : AbilityAnimationFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): PieceAnimation? {
        val plan = StrixRewindVisualPlan.from(event) ?: return null
        // Взятую ловушкой фигуру не воссоздаём призрачной копией.
        if (after.pieces()[plan.pieceId]?.position() != plan.to) return null
        return StrixRewindAnimation(plan)
    }
}

class StrixRewindVortexFactory : SpriteEffectFactory {
    private fun vortex(square: Position) = SpriteEffect(square, StrixRewindVisuals.DURATION,
        size = 164f, heightOffset = 70f, opacity = .78f,
        fadeOutSeconds = 3f * StrixRewindVisuals.DURATION / StrixRewindVisuals.FRAME_COUNT)

    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? =
        StrixRewindVisualPlan.from(event)?.let { vortex(it.from) }

    override fun createAll(event: GameEvent, before: GameSnapshot, after: GameSnapshot): List<SpriteEffect> {
        val plan = StrixRewindVisualPlan.from(event) ?: return emptyList()
        return listOf(vortex(plan.from), vortex(plan.to))
    }
}
