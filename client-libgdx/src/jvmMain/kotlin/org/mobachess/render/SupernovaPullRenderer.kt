package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import game.state.GameSnapshot
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.SupernovaPullTimeline

/** Круговой спрайт виден сверху и проецируется в перспективную плоскость доски. */
class SupernovaPullRenderer(assets: GameAssets) {
    private val timeline = SupernovaPullTimeline()
    private val texture = assets.texture(PATH)
    private val frames = TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }
    private val blender = SpriteFrameBlender()
    private val vertices = FloatArray(20)

    fun update(session: Any, snapshot: GameSnapshot, delta: Float) = timeline.update(session, snapshot, delta)
    fun pose(id: Long, destination: Position, geometry: BoardGeometry) = timeline.pose(id, destination, geometry)

    fun draw(batch: SpriteBatch, geometry: BoardGeometry) {
        timeline.active.forEach { effect ->
            draw(batch, geometry, effect.center, effect.radius, effect.age)
        }
    }

    fun draw(batch: SpriteBatch, geometry: BoardGeometry, center: Position, radius: Int, age: Float) {
        val effect = org.mobachess.presentation.animation.SupernovaPullVisual(center, emptyList(), radius, age)
            val frame = (effect.age / SupernovaPullTimeline.DURATION).coerceIn(0f, 1f) * 15f
            val index = frame.toInt().coerceIn(0, 15)
            val center = geometry.display(effect.center)
            val radius = (effect.radius + .5f) * (1f - .55f * effect.progress)
            val corners = listOf(-1f to -1f, -1f to 1f, 1f to 1f, 1f to -1f).map { (x, y) ->
                geometry.point(center.column + .5f + x * radius, center.row + .5f + y * radius)
            }
            val opacity = minOf((effect.age / .12f).coerceIn(0f, 1f),
                ((SupernovaPullTimeline.DURATION - effect.age) / .25f).coerceIn(0f, 1f)) * .85f
            val region = frames[index]
            blender.draw(batch, region, frames[(index + 1).coerceAtMost(15)], frame - index) {
                val color = Color.toFloatBits(1f, 1f, 1f, opacity)
                corners.forEachIndexed { i, point ->
                    val offset = i * 5
                    vertices[offset] = point.x
                    vertices[offset + 1] = point.y
                    vertices[offset + 2] = color
                    vertices[offset + 3] = if (i < 2) region.u else region.u2
                    vertices[offset + 4] = if (i == 0 || i == 3) region.v2 else region.v
                }
                batch.draw(region.texture, vertices, 0, vertices.size)
            }
    }

    fun dispose() = blender.dispose()
    companion object { const val PATH = "art/animations/supernova/supernova_skill_new.png" }
}
