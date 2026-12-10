package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.FigureStatusPlacement
import org.mobachess.presentation.animation.FigureStatusAnimation
import org.mobachess.presentation.animation.FigureStatusTimeline

/** Эффекты находятся в координатах модели и следуют её переносу, масштабу и прозрачности. */
class FigureStatusRenderer(private val assets: GameAssets) {
    private val timeline = FigureStatusTimeline()
    private val smoke = UltimateReadySmokeRenderer(assets)
    private val blender = SpriteFrameBlender()
    private val sheets = mutableMapOf<FigureStatusAnimation, List<TextureRegion>>()
    fun update(owner: Any, active: Map<Long, Set<FigureStatusAnimation>>, delta: Float) = timeline.update(owner,active,delta)
    fun draw(batch: SpriteBatch, id: Long, heroId: String?, x: Float, y: Float, width: Float, height: Float,
             scale: Float, opacity: Float, face: Boolean = true, readinessHeroId: String? = heroId) {
        if (opacity <= 0f) return
        val active = FigureStatusAnimation.entries.filter { timeline.age(id,it) != null }.toSet()
        val slots = FigureStatusPlacement.slots(heroId,x,y,width,height,scale,active,face)
        val previous = batch.packedColor
        try {
            FigureStatusAnimation.entries.forEach { status ->
                val age = timeline.age(id,status) ?: return@forEach
                if (face && status == FigureStatusAnimation.ULTIMATE_READY &&
                    smoke.draw(batch, readinessHeroId, age, x, y, width, height, opacity)) return@forEach

                val bounds = slots[status] ?: return@forEach
                val frames = sheets.getOrPut(status) {
                    val texture = assets.texture(status.assetPath)
                    require(texture.width % 4 == 0 && texture.height % 4 == 0) { "Status sheet must contain 4×4 frames" }
                    TextureRegion.split(texture,texture.width/4,texture.height/4).flatMap { it.toList() }
                }
                val sample = status.sample(age)
                val size = bounds.size
                val cy = bounds.y
                val centerX = bounds.x
                batch.setColor(1f,1f,1f,opacity)
                blender.draw(batch,frames[sample.current],frames[sample.next],sample.blend) {
                    batch.draw(frames[sample.current],centerX-size/2,cy-size/2,size,size)
                }
            }
        } finally { batch.packedColor = previous }
    }
    fun dispose() { smoke.dispose(); blender.dispose() }
}
