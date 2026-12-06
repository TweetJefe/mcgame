package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.MathUtils
import game.state.GameSnapshot
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.DirectedBeamFactory
import org.mobachess.presentation.animation.DirectedBeamTimeline
import org.mobachess.presentation.animation.SpriteFrameSample
import kotlin.math.atan2
import kotlin.math.hypot

/** Горизонтальный исходный спрайт вытягивается и поворачивается между исполнителем и целью. */
class DirectedBeamRenderer(assets: GameAssets, path: String, factory: DirectedBeamFactory) {
    private val timeline = DirectedBeamTimeline(factory)
    private val blender = SpriteFrameBlender()
    private val texture = assets.texture(path)
    private val frames = TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }

    fun update(session: Any, state: GameSnapshot, delta: Float) = timeline.update(session, state, delta)

    fun draw(batch: SpriteBatch, geometry: BoardGeometry) {
        val previousColor = batch.packedColor
        timeline.active.forEach { playing ->
            draw(batch, geometry, playing.beam, playing.age)
        }
        batch.setPackedColor(previousColor)
    }

    fun draw(batch: SpriteBatch, geometry: BoardGeometry, beam: org.mobachess.presentation.animation.DirectedBeam, age: Float) {
        val previousColor = batch.packedColor
        try {
            val fromGround = geometry.anchor(beam.from)
            val toGround = geometry.anchor(beam.to)
            val fromDepth = 1f - geometry.display(beam.from).row * .027f
            val toDepth = 1f - geometry.display(beam.to).row * .027f
            val from = Point(fromGround.x, fromGround.y + 50f * fromDepth)
            val to = Point(toGround.x, toGround.y + 44f * toDepth)
            val growth = Interpolation.pow3Out.apply((age / .065f).coerceIn(0f, 1f))
            val length = hypot(to.x - from.x, to.y - from.y) * growth
            if (length < 1f) return
            val height = 88f * (fromDepth + toDepth) / 2
            val angle = atan2(to.y - from.y, to.x - from.x) * MathUtils.radiansToDegrees
            val opacity = (age / .025f).coerceIn(0f, 1f) *
                ((beam.duration - age) / .13f).coerceIn(0f, 1f)
            batch.setColor(1f, 1f, 1f, opacity)
            val sample = SpriteFrameSample.interpolated(age / beam.duration, frames.size)
            blender.draw(batch, frames[sample.current], frames[sample.next], sample.blend) {
                batch.draw(frames[sample.current], from.x, from.y - height / 2, 0f, height / 2,
                    length, height, 1f, 1f, angle)
            }
        } finally { batch.setPackedColor(previousColor) }
    }

    fun dispose() = blender.dispose()
}
