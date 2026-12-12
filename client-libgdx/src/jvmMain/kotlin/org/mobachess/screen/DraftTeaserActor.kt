package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable

/** Заполняет рамку без искажения пропорций и обрезает только внешний фон объявления. */
class DraftTeaserActor(private val poster: TextureRegion) : Actor() {
    private val vertices = FloatArray(20)
    private val outline = floatArrayOf(
        .08f, 0f, .92f, 0f, 1f, .08f, 1f, .92f,
        .92f, 1f, .08f, 1f, 0f, .92f, 0f, .08f
    )

    init {
        touchable = Touchable.disabled
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        if (width <= 0f || height <= 0f) return

        val scale = maxOf(width / poster.regionWidth, height / poster.regionHeight)
        val du = (poster.u2 - poster.u) * width / (poster.regionWidth * scale)
        val dv = (poster.v2 - poster.v) * height / (poster.regionHeight * scale)
        val u = (poster.u + poster.u2 - du) / 2f
        val v = (poster.v + poster.v2 - dv) / 2f
        val packed = Color(color.r, color.g, color.b, color.a * parentAlpha).toFloatBits()

        fun vertex(index: Int, px: Float, py: Float) {
            val offset = index * 5
            vertices[offset] = x + px * width
            vertices[offset + 1] = y + py * height
            vertices[offset + 2] = packed
            vertices[offset + 3] = u + px * du
            vertices[offset + 4] = v + (1f - py) * dv
        }

        for (index in 0 until outline.size / 2) {
            val next = (index + 1) % (outline.size / 2)
            vertex(0, .5f, .5f)
            vertex(1, outline[index * 2], outline[index * 2 + 1])
            vertex(2, outline[next * 2], outline[next * 2 + 1])
            vertex(3, outline[next * 2], outline[next * 2 + 1])
            batch.draw(poster.texture, vertices, 0, vertices.size)
        }
    }
}
