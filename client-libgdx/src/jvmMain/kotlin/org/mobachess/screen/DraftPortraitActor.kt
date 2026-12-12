package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.scenes.scene2d.Actor
import org.mobachess.assets.HeroPortraitCatalog

/** Портрет заполняет вырез со скошенными углами; рамка и соседние клетки не затрагиваются. */
class DraftPortraitActor(region: TextureRegion, private val grayscale: Boolean,
                         private val grayShader: ShaderProgram, eyeFocus: HeroPortraitCatalog.EyeFocus? = null,
                         val frame: DraftPortraitFrame? = null) : Actor() {
    private val source = TextureRegion(region)
    private val vertices = FloatArray(20)
    private val outline = floatArrayOf(.08f,0f, .92f,0f, 1f,.08f, 1f,.92f,
        .92f,1f, .08f,1f, 0f,.92f, 0f,.08f)

    init {
        eyeFocus?.let { focus ->
            source.setRegion(TextureRegion(region.texture,
                region.regionX + (region.regionWidth * (focus.x - .28f)).toInt(),
                region.regionY + (region.regionHeight * (focus.y - .065f)).toInt(),
                (region.regionWidth * .56f).toInt().coerceAtLeast(1),
                (region.regionHeight * .13f).toInt().coerceAtLeast(1)))
        }
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        frame?.backing(batch, this, parentAlpha)
        val inset = frame?.inset ?: 0f
        val imageWidth = width - 2 * inset
        val imageHeight = height - 2 * inset
        val oldShader = batch.shader
        if (grayscale) batch.shader = grayShader
        val packed = Color(color.r, color.g, color.b, color.a * parentAlpha).toFloatBits()
        val fill = maxOf(imageWidth / source.regionWidth, imageHeight / source.regionHeight)
        val du = (source.u2 - source.u) * imageWidth / (source.regionWidth * fill)
        val dv = (source.v2 - source.v) * imageHeight / (source.regionHeight * fill)
        val u = (source.u + source.u2 - du) / 2f
        val v = (source.v + source.v2 - dv) / 2f
        fun vertex(index: Int, px: Float, py: Float) {
            val offset = index * 5
            vertices[offset] = x + inset + px * imageWidth
            vertices[offset + 1] = y + inset + py * imageHeight
            vertices[offset + 2] = packed
            vertices[offset + 3] = u + px * du
            vertices[offset + 4] = v + (1f - py) * dv
        }
        for (i in 0 until 8) {
            val next = (i + 1) % 8
            vertex(0, .5f, .5f)
            vertex(1, outline[i * 2], outline[i * 2 + 1])
            vertex(2, outline[next * 2], outline[next * 2 + 1])
            vertex(3, outline[next * 2], outline[next * 2 + 1])
            batch.draw(source.texture, vertices, 0, vertices.size)
        }
        if (grayscale) batch.shader = oldShader
        frame?.mark(batch, this, parentAlpha)
    }
}
