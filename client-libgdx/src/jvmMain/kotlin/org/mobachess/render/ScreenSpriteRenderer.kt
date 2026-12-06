package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import game.state.GameSnapshot
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.ScreenSpriteAnimationFactory
import org.mobachess.presentation.animation.ScreenSpriteAnimationTimeline

/** Рисует эффект в координатах всего игрового экрана, поверх доски и интерфейса. */
class ScreenSpriteRenderer(assets: GameAssets, path: String, factory: ScreenSpriteAnimationFactory) {
    private val blender = SpriteFrameBlender()
    private val timeline = ScreenSpriteAnimationTimeline(factory)
    private val texture = assets.texture(path)
    private val frames = TextureRegion.split(texture, texture.width / 4, texture.height / 4)
        .flatMap { it.toList() }

    fun update(session: Any, state: GameSnapshot, delta: Float) = timeline.update(session, state, delta)

    fun dispose() = blender.dispose()

    fun draw(batch: SpriteBatch, width: Float, height: Float) {
        val previousColor = batch.packedColor
        batch.setColor(1f, 1f, 1f, 1f)
        timeline.active.forEach { playing ->
            val pose = playing.animation.pose(playing.age, width, height)
            val half = pose.size / 2f
            val sample = playing.animation.frameSample(playing.age, frames.size)
            val frame = frames[sample.current]
            batch.setColor(1f, 1f, 1f, pose.opacity)
            blender.draw(batch, frame, frames[sample.next], sample.blend) {
                batch.draw(frame, pose.x - half, pose.y - half, half, half,
                    pose.size, pose.size, 1f, 1f, pose.rotation)
            }
        }
        batch.setPackedColor(previousColor)
    }
}
