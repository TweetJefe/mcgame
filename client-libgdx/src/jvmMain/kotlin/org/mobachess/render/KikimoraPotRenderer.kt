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
import org.mobachess.presentation.animation.KikimoraPotEffectFactory

/** Рисунок меняется под вихрем; постоянный горшок остаётся обычной моделью препятствия. */
class KikimoraPotRenderer(private val assets: GameAssets) {
    private data class Art(val texture: Texture, val region: TextureRegion)
    private val modelArt = load(KikimoraPotEffectFactory.MODEL_PATH, 0xFFFFFF, true)
    private val effect = StationarySpriteEffectRenderer(assets, KikimoraPotEffectFactory.PATH,
        KikimoraPotEffectFactory())

    fun update(session: Any, state: GameSnapshot, delta: Float) = effect.update(session, state, delta)
    fun modelFor(piece: PieceState): PieceState = effect.modelFor(piece)

    fun drawModel(batch: SpriteBatch, anchor: Point, depth: Float, sizeScale: Float, opacity: Float) {
        val previousColor = batch.packedColor
        try {
            val region = modelArt.region
            val reference = assets.heroSprite(game.heroes.HeroType.KIKIMORA)
            val referenceHeight = reference?.let {
                it.regionHeight * minOf(85f / it.regionWidth, 104f / it.regionHeight)
            } ?: 80f
            val fit = minOf(85f * depth * sizeScale / region.regionWidth,
                referenceHeight * depth * sizeScale / region.regionHeight)
            batch.setColor(1f, 1f, 1f, opacity)
            batch.draw(region, anchor.x - region.regionWidth * fit / 2, anchor.y,
                region.regionWidth * fit, region.regionHeight * fit)
        } finally { batch.setPackedColor(previousColor) }
    }

    fun drawEffect(batch: SpriteBatch, state: GameSnapshot, geometry: BoardGeometry) {
        effect.draw(batch, geometry, filter = { playing ->
            state.pieces()[playing.effect.subjectId]?.let {
                it.position() != null && VisibilityRules.pieceVisible(state, it)
            } == true
        })
    }

    private fun load(path: String, background: Int, crop: Boolean): Art {
        val image = Pixmap(Gdx.files.internal(path))
        image.setBlending(Pixmap.Blending.None)
        var left = image.width; var top = image.height; var right = -1; var bottom = -1
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val pixel = image.getPixel(x, y)
            if (pixel ushr 8 == background) image.drawPixel(x, y, 0)
            else if ((pixel and 255) > 24) {
                left = minOf(left, x); top = minOf(top, y)
                right = maxOf(right, x); bottom = maxOf(bottom, y)
            }
        }
        val texture = Texture(image).apply { setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear) }
        image.dispose()
        val region = if (crop && right >= left) TextureRegion(texture, left, top, right - left + 1, bottom - top + 1)
            else TextureRegion(texture)
        return Art(texture, region)
    }

    fun dispose() { effect.dispose(); modelArt.texture.dispose() }
}
