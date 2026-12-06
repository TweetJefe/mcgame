package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Circle
import kotlin.math.cos
import kotlin.math.sin

/** Круглая геометрия обрезает портрет без изменения PNG и состояния шейдера Batch. */
class CircularPortraitRenderer {
    private val vertices = FloatArray(20)

    fun draw(batch: Batch, region: TextureRegion, circle: Circle) {
        val u = (region.u + region.u2) / 2f
        val v = (region.v + region.v2) / 2f
        val side = minOf(region.regionWidth, region.regionHeight).toFloat()
        val du = (region.u2 - region.u) * side / region.regionWidth / 2f
        val dv = (region.v2 - region.v) * side / region.regionHeight / 2f
        val color = batch.packedColor
        fun vertex(index: Int, x: Float, y: Float) {
            val offset = index * 5
            vertices[offset] = circle.x + x * circle.radius
            vertices[offset + 1] = circle.y + y * circle.radius
            vertices[offset + 2] = color
            vertices[offset + 3] = u + x * du
            vertices[offset + 4] = v - y * dv
        }
        // Последняя вершина повторяется: каждый четырёхугольник Batch образует сектор-треугольник.
        for (i in 0 until 96) {
            val a = i * Math.PI * 2 / 96
            val b = (i + 1) * Math.PI * 2 / 96
            vertex(0, 0f, 0f)
            vertex(1, cos(a).toFloat(), sin(a).toFloat())
            vertex(2, cos(b).toFloat(), sin(b).toFloat())
            vertex(3, cos(b).toFloat(), sin(b).toFloat())
            batch.draw(region.texture, vertices, 0, vertices.size)
        }
    }
}
