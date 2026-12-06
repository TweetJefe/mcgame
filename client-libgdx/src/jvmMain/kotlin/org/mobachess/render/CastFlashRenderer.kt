package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.utils.Disposable
import game.heroes.HeroType
import game.heroes.faun.FaunView
import model.Position
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import game.state.GameSnapshot
import org.mobachess.presentation.CastFlash
import org.mobachess.presentation.HeroVisuals

/** Общий мягкий ореол за фигурами: расширение и затухание без изменения спрайтов. */
class CastFlashRenderer : Disposable {
    private val texture: Texture
    private val colors = mutableMapOf<String, Color>()

    init {
        val pixmap = Pixmap(128, 128, Pixmap.Format.RGBA8888)
        pixmap.setBlending(Pixmap.Blending.None)
        for (y in 0 until 128) for (x in 0 until 128) {
            val dx = (x + .5f - 64f) / 64f
            val dy = (y + .5f - 64f) / 64f
            val falloff = (1f - dx * dx - dy * dy).coerceIn(0f, 1f)
            pixmap.setColor(1f, 1f, 1f, falloff * falloff)
            pixmap.drawPixel(x, y)
        }
        texture = Texture(pixmap)
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
        pixmap.dispose()
    }

    fun draw(batch: SpriteBatch, flashes: List<CastFlash>, state: GameSnapshot, geometry: BoardGeometry) {
        if (flashes.isEmpty()) return
        val previous = batch.packedColor
        flashes.forEach { flash ->
            val piece = state.pieces()[flash.actorId]
            if (piece != null && !FaunView.visible(state, piece)) return@forEach
            val square = piece?.position() ?: flash.origin
            val anchor = geometry.anchor(square)
            val depth = 1f - geometry.display(square).row * .027f
            drawFlash(batch,flash,anchor,depth,1f)
        }
        batch.setPackedColor(previous)
    }


    /** Серверные события уже отфильтрованы: невидимого исполнителя не восстанавливаем из истории. */
    fun draw(batch: SpriteBatch, state: ClientGameState,
             timeline: OnlineAbilityTimeline,
             geometry: BoardGeometry, visibility: (Int) -> Float) {
        val flashes = timeline.active.map { it.event to it.age } + timeline.terrainActive.map { it.event to it.age }
        val previous = batch.packedColor
        try {
            flashes.distinctBy { it.first.id }.forEach { (event,age) ->
                if(event.canonicalKind!="ABILITY_USED" || age>=HeroVisuals.CAST_FLASH_SECONDS) return@forEach
                val actor = state.pieces.firstOrNull { it.id==event.actorId } ?: return@forEach
                val opacity = visibility(actor.id)*(if(actor.invisible) .55f else 1f)
                if(opacity<=0f) return@forEach
                val hero = HeroType.entries.firstOrNull { it.name==actor.heroId } ?: return@forEach
                val square = Position(actor.position.row,actor.position.column)
                drawFlash(batch,CastFlash(actor.id.toLong(),hero,square,age),geometry.anchor(square),
                    BoardFigureLayout.depth(geometry.display(square).row.toFloat()),opacity)
            }
        } finally { batch.packedColor = previous }
    }

    private fun drawFlash(batch: SpriteBatch, flash: CastFlash, anchor: Point, depth: Float, visibility: Float) {
        val progress = (flash.age / HeroVisuals.CAST_FLASH_SECONDS).coerceIn(0f, 1f)
        val size = 138f * depth * (1f + .28f * progress)
        val hex = HeroVisuals.castColor(flash.hero)
        val color = colors.getOrPut(hex) { Color.valueOf(hex) }
        val fade = ((progress - .15f) / .85f).coerceIn(0f, 1f)
        val opacity = 1f - fade * fade * (3f - 2f * fade)
        batch.setColor(color.r, color.g, color.b, .85f * opacity * visibility)
        batch.draw(texture, anchor.x - size / 2f, anchor.y + 40f * depth - size / 2f, size, size)
    }

    override fun dispose() { texture.dispose(); colors.clear() }
}
