package org.mobachess.screen

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import kotlin.math.exp

/** Размер наведения меняет только рисунок, оставляя стабильную область клика. */
class MenuImageButton(private val region: TextureRegion, action: () -> Unit, private val onHover: (Boolean) -> Unit = {}) : Actor() {
    private var hovered = false
    var visualScale = 1f
        private set

    init {
        addListener(object : InputListener() {
            override fun enter(event: InputEvent?, x: Float, y: Float, pointer: Int, fromActor: Actor?) {
                if (pointer == -1) { hovered = true; onHover(true) }
            }
            override fun exit(event: InputEvent?, x: Float, y: Float, pointer: Int, toActor: Actor?) {
                if (pointer == -1) { hovered = false; onHover(false) }
            }
        })
        addListener(object : ClickListener() {
            override fun clicked(event: InputEvent?, x: Float, y: Float) { action() }
        })
    }

    override fun act(delta: Float) {
        super.act(delta)
        val target = if (hovered) 1.12f else 1f
        visualScale += (target - visualScale) * (1f - exp(-14f * delta.coerceAtLeast(0f)))
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        val fit = minOf(width / region.regionWidth, height / region.regionHeight)
        val w = region.regionWidth * fit * visualScale
        val h = region.regionHeight * fit * visualScale
        val saved = batch.packedColor
        batch.setColor(color.r, color.g, color.b, color.a * parentAlpha)
        batch.draw(region, x + (region.regionWidth * fit - w) / 2f, y + (height - h) / 2f, w, h)
        batch.setPackedColor(saved)
    }
}
