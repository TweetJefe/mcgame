package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.MathUtils
import game.state.GameSnapshot
import game.state.PieceState
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.LightningBeam
import org.mobachess.presentation.animation.LightningPlane
import org.mobachess.presentation.animation.LightningTimeline
import org.mobachess.presentation.animation.ZeusLightningPlanFactory
import kotlin.math.atan2
import kotlin.math.hypot

/** Один спрайт служит наземным перемычкам цепи и вертикальным ударам с неба. */
class LightningSpriteRenderer(assets: GameAssets) {
    private val timeline = LightningTimeline()
    private val texture = assets.texture(ZeusLightningPlanFactory.PATH)
    private val frames = TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }

    fun update(session: Any, state: GameSnapshot, delta: Float) = timeline.update(session, state, delta)

    fun retainedPieces(): List<PieceState> = timeline.retainedPieces()

    fun draw(batch: SpriteBatch, geometry: BoardGeometry, plane: LightningPlane, skyHeight: Float = 1000f) {
        val visible = timeline.active.filter { it.visible && it.beam.plane == plane }
        if (visible.isEmpty()) return
        val previousColor = batch.packedColor
        try {
            visible.forEach { playing ->
                val beam = playing.beam
                val ground = geometry.anchor(beam.to)
                val from = if (plane == LightningPlane.SKY) Point(ground.x, skyHeight)
                    else geometry.anchor(requireNotNull(beam.from))
                val progress = Interpolation.pow2Out.apply((playing.localAge / LightningBeam.TRAVEL_SECONDS).coerceIn(0f, 1f))
                val target = Point(MathUtils.lerp(from.x, ground.x, progress), MathUtils.lerp(from.y, ground.y, progress))
                val length = hypot(from.x - target.x, from.y - target.y)
                if (length < 1f) return@forEach
                val depth = 1f - geometry.display(beam.to).row * .027f
                val width = (if (plane == LightningPlane.SKY) 94f else 54f) * depth
                val alpha = (playing.localAge / .02f).coerceIn(0f, 1f) *
                    ((beam.duration - playing.localAge) / .10f).coerceIn(0f, 1f)
                batch.setColor(1f, 1f, 1f, alpha)
                val frame = ((playing.localAge / beam.duration) * frames.size).toInt().coerceIn(frames.indices)
                val angle = atan2(from.y - target.y, from.x - target.x) * MathUtils.radiansToDegrees - 90f
                batch.draw(frames[frame], target.x - width / 2f, target.y, width / 2f, 0f,
                    width, length, 1f, 1f, angle)
            }
            batch.flush()
        } finally {
            batch.setPackedColor(previousColor)
        }
    }

}
