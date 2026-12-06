package org.mobachess.presentation.animation

import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.MathUtils
import game.heroes.strix.StrixAbility
import game.history.GameEvent

/** Траектория и вращение считаются каждый кадр, независимо от частоты кадров исходного рисунка. */
class StrixClockAnimation : ScreenSpriteAnimation {
    override val duration = ENTER_SECONDS + CENTER_SECONDS + EXIT_SECONDS

    override fun pose(age: Float, width: Float, height: Float): ScreenSpritePose {
        val time = age.coerceIn(0f, duration)
        val baseSize = minOf(width, height) * .54f
        val margin = baseSize * .8f
        val centerX = width / 2f
        val centerY = height / 2f
        // Один путь от центра вниз: вход проходит его в обратном направлении.
        val outwardProgress = when {
            time < ENTER_SECONDS -> Interpolation.pow3In.apply(1f - time / ENTER_SECONDS)
            time < ENTER_SECONDS + CENTER_SECONDS -> 0f
            else -> Interpolation.pow3In.apply((time - ENTER_SECONDS - CENTER_SECONDS) / EXIT_SECONDS)
        }
        val y = MathUtils.lerp(centerY, -margin, outwardProgress)
        val scale = MathUtils.lerp(1f, .9f, outwardProgress)
        return ScreenSpritePose(centerX, y, baseSize * scale, 25f - 420f * time / duration)
    }

    override fun frameIndex(age: Float, frameCount: Int): Int {
        val step = (age.coerceAtLeast(0f) * 16f).toInt()
        // В первых кадрах наклон самих часов скачет. В последних четырёх он одинаковый:
        // частицы анимируются спрайтом, а всё вращение часов плавно выполняет LibGDX.
        val loopStart = (frameCount - 4).coerceAtLeast(0)
        return loopStart + step % (frameCount - loopStart)
    }

    companion object {
        const val EXIT_SECONDS = .9f
        const val ENTER_SECONDS = EXIT_SECONDS
        const val CENTER_SECONDS = .4f
    }
}

class StrixUltimateAnimationFactory : ScreenSpriteAnimationFactory {
    override fun create(event: GameEvent): ScreenSpriteAnimation? =
        if (event.isAbility(StrixAbility.TIME_SKIP)) StrixClockAnimation() else null

    companion object {
        const val PATH = "art/animations/strix/ult_sprite.png"
    }
}
