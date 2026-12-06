package org.mobachess.render

import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Circle

/** Общая геометрия картинки HUD и интерактивных ячеек в координатах исходного PNG. */
class HudLayout(sourceWidth: Int, sourceHeight: Int) {
    val bounds = Rectangle((1600f - 760f) / 2f, -95f, 760f, 760f * sourceHeight / sourceWidth)
    private val scale = bounds.width / sourceWidth

    val portrait: Circle get() = Circle(bounds.x + 512f * scale,
        bounds.y + bounds.height - 285f * scale, 90f * scale)

    fun itemSlot(index: Int): Rectangle {
        require(index in 0..2)
        return Rectangle(bounds.x + (699f + index * 100f) * scale,
            bounds.y + bounds.height - 323f * scale, 68f * scale, 72f * scale)
    }

    fun skillSlot(index: Int): Rectangle {
        require(index in 0..1)
        val left = if (index == 0) 76f else 219f
        return Rectangle(bounds.x + left * scale, bounds.y + bounds.height - 336f * scale, 94f * scale, 92f * scale)
    }
}

