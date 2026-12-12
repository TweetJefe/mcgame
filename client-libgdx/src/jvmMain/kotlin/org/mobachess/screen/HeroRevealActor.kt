package org.mobachess.screen

import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.utils.Scaling
import game.heroes.HeroType
import org.mobachess.assets.GameAssets

/** Портрет плавно раскрывается в полную модель одновременно с перемещением. */
internal class HeroRevealActor(
    assets: GameAssets, hero: HeroType, title: String, font: BitmapFont,
    private val portrait: TextureRegion, private val full: TextureRegion,
    private val origin: Rectangle, private val destination: Rectangle
) : HeroModelImage(assets, hero, title, full, font) {
    private var elapsed = 0f

    init {
        setScaling(Scaling.stretch)
        updateFrame()
    }

    override fun act(delta: Float) {
        super.act(delta)
        if (elapsed >= .55f) return
        elapsed += delta
        updateFrame()
    }

    private fun updateFrame() {
        val progress = Interpolation.pow3Out.apply((elapsed / .55f).coerceIn(0f, 1f))
        setBounds(MathUtils.lerp(origin.x, destination.x, progress), MathUtils.lerp(origin.y, destination.y, progress),
            MathUtils.lerp(origin.width, destination.width, progress), MathUtils.lerp(origin.height, destination.height, progress))
        frame.setRegion(MathUtils.lerp(portrait.u, full.u, progress), MathUtils.lerp(portrait.v, full.v, progress),
            MathUtils.lerp(portrait.u2, full.u2, progress), MathUtils.lerp(portrait.v2, full.v2, progress))
    }
}
