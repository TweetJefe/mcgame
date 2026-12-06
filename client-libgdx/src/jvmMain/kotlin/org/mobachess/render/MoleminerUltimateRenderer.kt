package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils
import game.state.GameSnapshot
import game.state.PieceState
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.MoleminerUltimateArt
import org.mobachess.presentation.animation.MoleminerUltimateTimeline
import org.mobachess.presentation.animation.SpriteFrameSample
import kotlin.math.PI
import kotlin.math.sin

class MoleminerUltimateRenderer(assets: GameAssets) {
    private val timeline = MoleminerUltimateTimeline()
    private val blender = SpriteFrameBlender()
    private val jumpTexture = assets.texture(MoleminerUltimateArt.JUMP_PATH)
    private val jumpFrames = TextureRegion.split(jumpTexture, jumpTexture.width / 4, jumpTexture.height / 4).flatMap { it.toList() }
    private val explosionTexture = assets.texture(MoleminerUltimateArt.EXPLOSION_PATH)
    private val explosionFrames = TextureRegion.split(explosionTexture, explosionTexture.width / 4, explosionTexture.height / 4).flatMap { it.toList() }

    fun update(session: Any, state: GameSnapshot, delta: Float) = timeline.update(session, state, delta)
    fun retainedPieces(): List<PieceState> = timeline.retainedPieces()

    fun draw(batch: SpriteBatch, geometry: BoardGeometry) {
        val previousColor = batch.packedColor
        try {
            timeline.active.forEach { playing ->
                draw(batch, geometry, playing.origin, playing.target, playing.age)
            }
        } finally {
            batch.setPackedColor(previousColor)
        }
    }

    fun draw(batch: SpriteBatch, geometry: BoardGeometry, origin: model.Position, target: model.Position, age: Float) {
        val previousColor = batch.packedColor
        try {
            if (age < MoleminerUltimateArt.TAKEOFF) return
            val from = geometry.anchor(origin)
            val to = geometry.anchor(target)
            val flight = age < MoleminerUltimateArt.IMPACT
            val progress = ((age - MoleminerUltimateArt.TAKEOFF) / MoleminerUltimateArt.FLIGHT).coerceIn(0f,1f)
            val depth = MathUtils.lerp(1f - geometry.display(origin).row * .027f,
                1f - geometry.display(target).row * .027f, progress)
            val x = MathUtils.lerp(from.x, to.x, progress)
            val ground = MathUtils.lerp(from.y, to.y, progress)
            val y = ground + if (flight) sin(PI * progress).toFloat() * 125f else 0f
            val size = (if (flight) 98f else 150f) * depth
            val frames = if (flight) jumpFrames else explosionFrames
            // Полёт использует прыжок и сворачивание в бомбочку; стоячие и посадочные кадры пропущены.
            val sample = if (flight) {
                val part = SpriteFrameSample.interpolated(progress, 10)
                SpriteFrameSample(4 + part.current, 4 + part.next, part.blend)
            } else SpriteFrameSample.interpolated((age - MoleminerUltimateArt.IMPACT) / MoleminerUltimateArt.EXPLOSION, frames.size)
            val opacity = if (flight) 1f else ((MoleminerUltimateArt.DURATION - age) / .2f).coerceIn(0f, 1f)
            batch.setColor(1f, 1f, 1f, opacity)
            blender.draw(batch, frames[sample.current], frames[sample.next], sample.blend) {
                batch.draw(frames[sample.current], x - size / 2, y - size * .04f, size, size)
            }
        } finally { batch.setPackedColor(previousColor) }
    }

    fun dispose() = blender.dispose()
}
