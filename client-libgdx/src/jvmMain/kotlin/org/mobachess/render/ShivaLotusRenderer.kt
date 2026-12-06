package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import game.heroes.shiva.ShivaMechanic
import game.state.GameSnapshot
import org.mobachess.assets.GameAssets
import kotlin.math.PI
import kotlin.math.cos

/** Раскрытие проигрывается один раз; живой лотос затем мягко пульсирует. */
class ShivaLotusRenderer(assets: GameAssets) {
    private var session: Any? = null
    private var ages = emptyMap<Long, Float>()
    private val texture = assets.texture(PATH)
    private val frames = TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }
    private val blender = SpriteFrameBlender()

    fun update(source: Any, state: GameSnapshot, delta: Float) {
        val loading = session !== source
        ages = state.mechanics().get(ShivaMechanic.KEY).lotuses().keys.associateWith { id ->
            if (loading) OPEN_SECONDS else ages[id]?.plus(delta.coerceAtLeast(0f)) ?: 0f
        }
        session = source
    }

    fun draw(batch: SpriteBatch, id: Long, anchor: Point, scale: Float, sizeScale: Float, opacity: Float) {
        val age = ages[id] ?: OPEN_SECONDS
        val frame = if (age < OPEN_SECONDS) age / OPEN_SECONDS * 11f
            else 11f + 2f * (1f - cos((age - OPEN_SECONDS) / 2.4f * (2 * PI).toFloat()))
        val index = frame.toInt().coerceIn(0, 15)
        val size = 100f * scale * sizeScale
        val saved = batch.packedColor
        try {
            batch.setColor(1f, 1f, 1f, opacity * (age / .12f).coerceIn(0f, 1f))
            blender.draw(batch, frames[index], frames[(index + 1).coerceAtMost(15)], frame - index) {
                batch.draw(frames[index], anchor.x - size / 2f, anchor.y - size * .15f, size, size)
            }
        } finally {
            batch.setPackedColor(saved)
        }
    }

    fun dispose() = blender.dispose()

    companion object {
        const val PATH = "art/animations/shiva/shiva_skill.png"
        private const val OPEN_SECONDS = 1.4f
    }
}
