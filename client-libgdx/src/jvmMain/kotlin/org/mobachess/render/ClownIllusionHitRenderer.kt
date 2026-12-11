package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.ClownIllusionHitAnimation

/** Один рисунок облака и один отсчёт кадров для локального и сетевого матча. */
class ClownIllusionHitRenderer(private val assets: GameAssets) {
    private val blender = SpriteFrameBlender()
    private val frames by lazy {
        val texture = assets.texture(ClownIllusionHitAnimation.PATH)
        // Нормализованные UV сохраняют все 16 кадров даже у PNG с размером, не кратным четырём.
        List(ClownIllusionHitAnimation.FRAMES) { index ->
            val column = index % 4; val row = index / 4
            TextureRegion(texture).apply { setRegion(column / 4f, row / 4f, (column + 1) / 4f, (row + 1) / 4f) }
        }
    }

    fun draw(batch: SpriteBatch, geometry: BoardGeometry, square: Position, age: Float, opacity: Float = 1f) {
        val localAge = age - ClownIllusionHitAnimation.SMOKE_START
        if (localAge < 0f || localAge >= ClownIllusionHitAnimation.SMOKE_SECONDS || opacity <= 0f) return
        val clock = localAge / ClownIllusionHitAnimation.SMOKE_SECONDS * ClownIllusionHitAnimation.FRAMES
        val frame = clock.toInt().coerceIn(0, frames.lastIndex)
        val next = (frame + 1).coerceAtMost(frames.lastIndex)
        val bounds = BoardEffectLayout.stationary(geometry, square, 176f, 72f)
        val previous = batch.packedColor
        try {
            batch.setColor(1f, 1f, 1f, opacity)
            blender.draw(batch, frames[frame], frames[next], clock - frame) {
                batch.draw(frames[frame], bounds.bottom.x - bounds.size / 2f, bounds.bottom.y, bounds.size, bounds.size)
            }
        } finally { batch.packedColor = previous }
    }

    fun dispose() = blender.dispose()
}
