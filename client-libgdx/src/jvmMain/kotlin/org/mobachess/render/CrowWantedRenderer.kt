package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.CrowAnimationArt

/** Постоянная метка награды: целый плакат, без огня и перьев анимации применения. */
class CrowWantedRenderer(private val assets: GameAssets) {
    data class ModelBounds(val x: Float, val y: Float, val width: Float, val height: Float)

    private var age = 0f
    private val poster by lazy {
        val texture = assets.texture(CrowAnimationArt.SKILL_PATH)
        val cellWidth = texture.width / 4
        val cellHeight = texture.height / 4
        // Третий кадр содержит целый плакат; рамка убирает прозрачные поля спрайтшита.
        TextureRegion(texture, cellWidth * 2 + cellWidth * 54 / 256, cellHeight * 40 / 256,
            cellWidth * 152 / 256, cellHeight * 184 / 256)
    }

    fun update(delta: Float) {
        age = (age + delta.coerceAtLeast(0f)) % 2.8f
    }

    fun draw(batch: SpriteBatch, model: ModelBounds, scale: Float, opacity: Float) {
        if (scale <= 0f || opacity <= 0f) return
        val width = 24f * scale
        val height = 30f * scale
        val sway = MathUtils.sin(age / 2.8f * MathUtils.PI2)
        // Зазор от верхнего левого края спрайта сохраняется даже при крайнем наклоне плаката.
        val x = model.x - width - 3f * scale
        val y = model.y + model.height - height * .6f + .75f * sway * scale
        val previous = batch.packedColor
        try {
            batch.setColor(1f, 1f, 1f, opacity)
            batch.draw(poster, x, y, width / 2f, height / 2f, width, height, 1f, 1f, 2f * sway)
        } finally {
            batch.packedColor = previous
        }
    }
}
