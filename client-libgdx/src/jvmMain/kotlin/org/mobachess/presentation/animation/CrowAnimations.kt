package org.mobachess.presentation.animation

import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.MathUtils
import game.heroes.bountycrow.BountyCrowAbility
import game.history.GameEvent
import game.state.GameSnapshot

object CrowAnimationArt {
    const val SKILL_PATH = "art/animations/bounty crow/bc_skill_sprite.png"
    const val ULTIMATE_PATH = "art/animations/bounty crow/bc_ult_sprite.png"
}

class CrowBountyEffectFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? {
        if (!event.isAbility(BountyCrowAbility.BOUNTY)) return null
        val square = event.to() ?: event.targetId()?.let { before.pieces()[it]?.position() } ?: return null
        return SpriteEffect(square, duration = 1.35f, size = 156f, heightOffset = 76f,
            fadeInSeconds = .12f, fadeOutSeconds = .24f, blendFrames = true)
    }
}

/** Глобальная кража: плавная материализация в центре экрана без перемещения по клеткам. */
class CrowUltimateAnimation : ScreenSpriteAnimation {
    override val duration = 1.8f

    override fun pose(age: Float, width: Float, height: Float): ScreenSpritePose {
        val enter = Interpolation.fade.apply((age / .24f).coerceIn(0f, 1f))
        val leave = Interpolation.fade.apply(((duration - age) / .3f).coerceIn(0f, 1f))
        val size = minOf(width, height) * .62f * MathUtils.lerp(.92f, 1f, enter) * MathUtils.lerp(.96f, 1f, leave)
        return ScreenSpritePose(width / 2f, height / 2f, size, 0f, enter * leave)
    }

    override fun frameIndex(age: Float, frameCount: Int): Int = frameSample(age, frameCount).current

    override fun frameSample(age: Float, frameCount: Int): SpriteFrameSample =
        SpriteFrameSample.interpolated(age / duration, frameCount)
}

class CrowUltimateAnimationFactory : ScreenSpriteAnimationFactory {
    override fun create(event: GameEvent): ScreenSpriteAnimation? =
        if (event.isAbility(BountyCrowAbility.STEAL)) CrowUltimateAnimation() else null
}
