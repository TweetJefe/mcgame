package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.MathUtils
import game.state.GameSnapshot
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.FaunCloudArt
import org.mobachess.presentation.animation.FaunCloudTimeline
import org.mobachess.presentation.animation.SpriteFrameSample
import kotlin.math.PI
import kotlin.math.sin

/** Дым проецируется четырьмя вершинами на клетки; вращающаяся банка летит над доской. */
class FaunCloudRenderer(assets: GameAssets) {
    private val timeline = FaunCloudTimeline()
    private val blender = SpriteFrameBlender()
    private fun frames(assets: GameAssets, path: String): List<TextureRegion> {
        val texture = assets.texture(path)
        return TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }
    }
    private val throwFrames = frames(assets, FaunCloudArt.THROW_PATH)
    private val cloudFrames = frames(assets, FaunCloudArt.CLOUD_PATH)
    // В первом кадре второго листа банка без большого шлейфа: вращается вокруг собственного центра.
    private val bottle = TextureRegion(cloudFrames[0], 78, 116, 102, 112)
    private val vertices = FloatArray(20)

    fun update(session: Any, state: GameSnapshot, delta: Float) = timeline.update(session, state, delta)

    fun drawGround(batch: SpriteBatch, geometry: BoardGeometry) {
        val previousColor = batch.packedColor
        try {
            timeline.throws.filter { it.age >= FaunCloudArt.FLIGHT_SECONDS }.forEach { playing ->
                val progress = (playing.age - FaunCloudArt.FLIGHT_SECONDS) / FaunCloudArt.IMPACT_SECONDS
                val index = 8 + (progress * 3).toInt().coerceIn(0, 2)
                project(batch, throwFrames[index], geometry.corners(playing.cloud.center()), .8f * (1f - progress))
            }
            timeline.patches.filter { it.growth > 0f }.forEach { patch ->
                val sample = if (patch.growth < 1f) {
                    val t = patch.growth * 4
                    val current = t.toInt().coerceIn(0, 3)
                    SpriteFrameSample(3 + current, 4 + current, t - current)
                } else {
                    val t = ((patch.age / 1.2f) % 1f) * 8
                    val current = t.toInt().coerceIn(0, 7)
                    SpriteFrameSample(8 + current, 8 + (current + 1) % 8, Interpolation.smooth.apply(t - current))
                }
                val alpha = FaunCloudArt.OPACITY * Interpolation.smooth.apply(patch.growth)
                blender.draw(batch, cloudFrames[sample.current], cloudFrames[sample.next], sample.blend) {
                    patch.cells.forEach { project(batch, cloudFrames[sample.current], geometry.corners(it), alpha) }
                }
            }
        } finally {
            batch.setPackedColor(previousColor)
        }
    }

    private fun project(batch: SpriteBatch, region: TextureRegion, corners: List<Point>, alpha: Float) {
        val color = Color.toFloatBits(1f, 1f, 1f, alpha)
        val order = intArrayOf(0, 3, 2, 1)
        for (index in order.indices) {
            val point = corners[order[index]]
            val offset = index * 5
            vertices[offset] = point.x
            vertices[offset + 1] = point.y
            vertices[offset + 2] = color
            vertices[offset + 3] = if (index < 2) region.u else region.u2
            vertices[offset + 4] = if (index == 0 || index == 3) region.v2 else region.v
        }
        batch.draw(region.texture, vertices, 0, vertices.size)
    }

    fun drawBottle(batch: SpriteBatch, geometry: BoardGeometry) {
        val previousColor = batch.packedColor
        try {
            batch.setColor(1f, 1f, 1f, 1f)
            timeline.throws.filter { it.age < FaunCloudArt.FLIGHT_SECONDS }.forEach { playing ->
                drawBottle(batch, geometry, playing.origin, playing.cloud.center(), playing.age)
            }
        } finally {
            batch.setPackedColor(previousColor)
        }
    }

    fun drawBottle(batch: SpriteBatch, geometry: BoardGeometry, origin: model.Position, target: model.Position, age: Float) {
        if(age < 0f || age >= FaunCloudArt.FLIGHT_SECONDS) return
        val previousColor = batch.packedColor
        try {
            batch.setColor(1f, 1f, 1f, 1f)
            val t = (age / FaunCloudArt.FLIGHT_SECONDS).coerceIn(0f, 1f)
            val from = geometry.anchor(origin)
            val corners = geometry.corners(target)
            val to = Point(corners.sumOf { it.x.toDouble() }.toFloat() / 4, corners.sumOf { it.y.toDouble() }.toFloat() / 4)
            val depth = MathUtils.lerp(1f - geometry.display(origin).row * .027f,
                1f - geometry.display(target).row * .027f, t)
            val x = MathUtils.lerp(from.x, to.x, t)
            val y = MathUtils.lerp(from.y + 44f * depth, to.y, t) + sin(PI * t).toFloat() * 100f
            val width = 32f * depth
            val height = width * bottle.regionHeight / bottle.regionWidth
            batch.draw(bottle, x - width / 2, y - height / 2, width / 2, height / 2,
                width, height, 1f, 1f, -t * 620f)
        } finally { batch.setPackedColor(previousColor) }
    }

    fun dispose() = blender.dispose()
}
