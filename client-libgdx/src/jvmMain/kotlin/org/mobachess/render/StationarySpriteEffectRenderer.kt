package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import game.state.GameSnapshot
import game.state.PieceState
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.PlayingSpriteEffect
import org.mobachess.presentation.animation.SpriteEffectFactory
import org.mobachess.presentation.animation.SpriteEffectTimeline
import org.mobachess.presentation.animation.SpriteFrameSample

enum class SpriteEffectLayer { FULL, BEHIND, IN_FRONT }

/** Однократное проигрывание спрайтшита поверх фигуры, с учётом перспективы доски. */
class StationarySpriteEffectRenderer(
    assets: GameAssets,
    path: String,
    factory: SpriteEffectFactory,
    columns: Int = 4,
    rows: Int = 4,
    textureOverride: com.badlogic.gdx.graphics.Texture? = null
) {
    private val blender = SpriteFrameBlender()
    private val timeline = SpriteEffectTimeline(factory)
    private val texture = textureOverride ?: assets.texture(path)
    private val frames = TextureRegion.split(texture, texture.width / columns, texture.height / rows)
        .flatMap { it.toList() }
    private val frontHeight = (frames.first().regionHeight * .4f).toInt()
    private val frontFraction = frontHeight.toFloat() / frames.first().regionHeight
    private val behindFrames = frames.map { TextureRegion(it, 0, 0, it.regionWidth, it.regionHeight - frontHeight) }
    private val frontFrames = frames.map { TextureRegion(it, 0, it.regionHeight - frontHeight, it.regionWidth, frontHeight) }


    fun update(session: Any, snapshot: GameSnapshot, delta: Float) = timeline.update(session, snapshot, delta)

    fun modelFor(piece: PieceState): PieceState = timeline.modelFor(piece, frames.size)

    fun retainedPieces(): List<PieceState> = timeline.retainedPieces(frames.size)

    fun effects(): List<PlayingSpriteEffect> = timeline.active

    fun dispose() = blender.dispose()

    fun draw(batch: SpriteBatch, geometry: BoardGeometry, layer: SpriteEffectLayer = SpriteEffectLayer.FULL, filter: (PlayingSpriteEffect) -> Boolean = { true }) {
        val previousColor = batch.packedColor
        batch.setColor(1f, 1f, 1f, 1f)
        val selectedFrames = when (layer) {
            SpriteEffectLayer.FULL -> frames
            SpriteEffectLayer.BEHIND -> behindFrames
            SpriteEffectLayer.IN_FRONT -> frontFrames
        }
        timeline.active.filter { it.visible && filter(it) }.forEach { playing ->
            val effect = playing.effect
            val fade = if (effect.fadeOutSeconds > 0f)
                ((effect.duration - playing.localAge) / effect.fadeOutSeconds).coerceIn(0f, 1f) else 1f
            val appear = if (effect.fadeInSeconds > 0f) (playing.localAge / effect.fadeInSeconds).coerceIn(0f, 1f) else 1f
            batch.setColor(1f, 1f, 1f, effect.opacity * fade * appear)
            val anchor = geometry.anchor(effect.square)
            val scale = 1f - geometry.display(effect.square).row * .027f
            val bounds = BoardEffectLayout.stationary(geometry, effect.square, effect.size, effect.heightOffset)
            val size = bounds.size
            val frame = playing.frameIndex(frames.size)
            val sample = if (effect.blendFrames) SpriteFrameSample.interpolated(playing.localAge / effect.duration, frames.size)
                else SpriteFrameSample(frame, frame)
            val motion = effect.verticalMotion?.offset(playing.localAge / effect.duration) ?: 0f
            val bottom = bounds.bottom.y + motion * scale
            val y = if (layer == SpriteEffectLayer.BEHIND) bottom + size * frontFraction else bottom
            val height = when (layer) {
                SpriteEffectLayer.FULL -> size
                SpriteEffectLayer.BEHIND -> size * (1f - frontFraction)
                SpriteEffectLayer.IN_FRONT -> size * frontFraction
            }
            blender.draw(batch, selectedFrames[sample.current], selectedFrames[sample.next], sample.blend) {
                batch.draw(selectedFrames[sample.current], anchor.x - size / 2, y, size, height)
            }
        }
        batch.setPackedColor(previousColor)
    }
}
