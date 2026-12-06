package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.FigureStatusLayout
import org.mobachess.presentation.animation.FigureStatusAnimation
import org.mobachess.presentation.animation.FigureStatusTimeline

/** Эффекты находятся в координатах модели и следуют её переносу, масштабу и прозрачности. */
class FigureStatusRenderer(private val assets: GameAssets) {
    private val timeline = FigureStatusTimeline()
    private val blender = SpriteFrameBlender()
    private val sheets = mutableMapOf<FigureStatusAnimation, List<TextureRegion>>()
    fun update(owner: Any, active: Map<Long, Set<FigureStatusAnimation>>, delta: Float) = timeline.update(owner,active,delta)
    fun draw(batch: SpriteBatch, id: Long, heroId: String?, x: Float, y: Float, width: Float, height: Float,
             scale: Float, opacity: Float, face: Boolean = true) {
        if (opacity <= 0f) return
        val layout = FigureStatusLayout.forModel(heroId)
        val cx = x + width * layout.faceX
        val previous = batch.packedColor
        try {
            FigureStatusAnimation.entries.forEach { status ->
                val age = timeline.age(id,status) ?: return@forEach
                if (!face && status != FigureStatusAnimation.STUNNED && status != FigureStatusAnimation.KINGS_IMMUNITY) return@forEach
                val frames = sheets.getOrPut(status) {
                    val texture = assets.texture(status.assetPath)
                    require(texture.width % 4 == 0 && texture.height % 4 == 0) { "Status sheet must contain 4×4 frames" }
                    TextureRegion.split(texture,texture.width/4,texture.height/4).flatMap { it.toList() }
                }
                val sample = status.sample(age)
                val size = when(status) {
                    FigureStatusAnimation.STUNNED -> 53f
                    FigureStatusAnimation.BLIND -> 34f
                    FigureStatusAnimation.SILENCED -> 24f
                    FigureStatusAnimation.KINGS_IMMUNITY -> 32f
                } * scale
                val cy = y + when(status) {
                    FigureStatusAnimation.STUNNED -> height * (layout.eyesY + .15f).coerceAtLeast(.9f)
                    FigureStatusAnimation.BLIND -> height * layout.eyesY
                    FigureStatusAnimation.SILENCED -> height * layout.mouthY
                    FigureStatusAnimation.KINGS_IMMUNITY -> height * .60f
                }
                val centerX = if (status == FigureStatusAnimation.KINGS_IMMUNITY) x + width + 4f*scale else cx
                batch.setColor(1f,1f,1f,opacity)
                blender.draw(batch,frames[sample.current],frames[sample.next],sample.blend) {
                    batch.draw(frames[sample.current],centerX-size/2,cy-size/2,size,size)
                }
            }
        } finally { batch.packedColor = previous }
    }
    fun dispose() = blender.dispose()
}
