package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.badlogic.gdx.utils.Disposable
import kotlin.math.min
import kotlin.math.sqrt

/** Растягивается только середина. Толщина латунной окантовки остаётся одинаковой у разных панелей. */
internal class LossFrames : Disposable {
    private val textures = mutableListOf<Texture>()
    val outer = frame(22, "762F1F", "39130F", double = true)
    val white = frame(11, "40291C", "251510")
    val black = frame(11, "453C39", "251E1C")
    val counter = frame(7, "492814", "21100A")
    val badge = frame(4, "2A160A", "160B06")
    val circle = frame(25, "30180D", "160B06")
    val button = frame(7, "99562C", "4F230E", double = true)
    val hover = frame(7, "C6813E", "713414", double = true)

    private fun frame(radius: Int, middle: String, edge: String, double: Boolean = false): NinePatchDrawable {
        val margin = radius + 1
        val size = margin * 2 + 64
        val map = Pixmap(size, size, Pixmap.Format.RGBA8888)
        val light = Color.valueOf(middle)
        val dark = Color.valueOf(edge)
        val brass = Color.valueOf("E6AF5B")
        val shadow = Color.valueOf("743B19")
        val paint = Color()
        for (y in 0 until size) for (x in 0 until size) {
            val dx = radius - min(x, size - x - 1).toFloat()
            val dy = radius - min(y, size - y - 1).toFloat()
            val inset = radius - if (dx > 0 && dy > 0) sqrt(dx * dx + dy * dy) else maxOf(dx, dy)
            if (inset < -1f) continue
            if (inset < 1.5f || double && inset in 6f..7f) {
                paint.set(brass).lerp(shadow, .65f * y / size)
            } else {
                val weight = (inset / (size * .46f)).coerceIn(0f, 1f)
                paint.set(dark).lerp(light, weight * (1f - .4f * y / size))
            }
            paint.a = (inset + 1f).coerceIn(0f, 1f)
            map.drawPixel(x, y, Color.rgba8888(paint))
        }
        val texture = try { Texture(map) } finally { map.dispose() }
        textures.add(texture)
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
        return NinePatchDrawable(NinePatch(texture, margin, margin, margin, margin)).apply {
            setPadding(0f, 0f, 0f, 0f)
            minWidth = 0f
            minHeight = 0f
        }
    }

    override fun dispose() = textures.forEach { it.dispose() }
}
