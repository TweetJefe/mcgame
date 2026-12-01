package org.mobachess.render

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import game.state.GameSnapshot
import game.state.PieceState
import game.visibility.VisibilityRules
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.MineDetonationEffectFactory
import org.mobachess.presentation.animation.MinePlantEffectFactory
import org.mobachess.presentation.animation.MoleminerMineArt
import org.mobachess.presentation.animation.MoleminerUltimateArt
import org.mobachess.presentation.animation.PlayingSpriteEffect

class MoleminerMineRenderer(private val assets: GameAssets) {
    private val planting = StationarySpriteEffectRenderer(assets, MoleminerMineArt.PLANT_PATH, MinePlantEffectFactory())
    private val explosions = StationarySpriteEffectRenderer(assets, MoleminerUltimateArt.EXPLOSION_PATH, MineDetonationEffectFactory())
    private val bombTexture: Texture
    private val bomb: TextureRegion

    init {
        val image = Pixmap(Gdx.files.internal(MoleminerMineArt.BOMB_PATH))
        image.setBlending(Pixmap.Blending.None)
        // Точный белый фон не должен перекрывать клетку; оригинал PNG сохраняется.
        for (y in 0 until image.height) for (x in 0 until image.width) {
            if (image.getPixel(x, y) ushr 8 == 0xFFFFFF) image.drawPixel(x, y, 0)
        }
        var left = image.width; var top = image.height; var right = -1; var bottom = -1
        for (y in 0 until image.height) for (x in 0 until image.width) {
            if ((image.getPixel(x, y) and 255) > 24) {
                left = minOf(left, x); right = maxOf(right, x)
                top = minOf(top, y); bottom = maxOf(bottom, y)
            }
        }
        bombTexture = Texture(image).apply { setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear) }
        image.dispose()
        bomb = if (right >= left) TextureRegion(bombTexture, left, top, right - left + 1, bottom - top + 1)
            else TextureRegion(bombTexture)
    }

    fun update(session: Any, state: GameSnapshot, delta: Float) {
        planting.update(session, state, delta)
        explosions.update(session, state, delta)
    }

    private fun visiblePlant(state: GameSnapshot, playing: PlayingSpriteEffect): Boolean {
        val mine = state.mines().cells()[playing.effect.square] ?: return false
        val actor = state.pieces()[playing.effect.subjectId] ?: return false
        return mine.ownerId() == actor.id() && actor.position() == playing.effect.square &&
            VisibilityRules.mineVisible(state, playing.effect.square) && VisibilityRules.pieceVisible(state, actor)
    }

    fun replacesModel(state: GameSnapshot, piece: PieceState): Boolean = planting.effects().any {
        it.visible && it.effect.subjectId == piece.id() && visiblePlant(state, it)
    }

    fun drawBombs(batch: SpriteBatch, state: GameSnapshot, geometry: BoardGeometry) {
        val previousColor = batch.packedColor
        try {
            batch.setColor(1f, 1f, 1f, 1f)
            state.mines().cells().keys.filter { state.pieceAt(it) == null && VisibilityRules.mineVisible(state, it) }.forEach { square ->
                if (planting.effects().any { it.visible && it.effect.square == square && visiblePlant(state, it) }) return@forEach
                val point = geometry.anchor(square)
                val depth = 1f - geometry.display(square).row * .027f
                val owner = state.pieces().getValue(state.mines().cells().getValue(square).ownerId())
                val height = 104f * depth * assets.boardHeightRatio(owner)
                val scale = minOf(85f * depth / bomb.regionWidth, height / bomb.regionHeight)
                batch.draw(bomb, point.x - bomb.regionWidth * scale / 2, point.y,
                    bomb.regionWidth * scale, bomb.regionHeight * scale)
            }
        } finally { batch.setPackedColor(previousColor) }
    }

    fun drawEffects(batch: SpriteBatch, state: GameSnapshot, geometry: BoardGeometry) {
        planting.draw(batch, geometry, filter = { visiblePlant(state, it) })
        explosions.draw(batch, geometry)
    }

    fun dispose() { planting.dispose(); explosions.dispose(); bombTexture.dispose() }
}
