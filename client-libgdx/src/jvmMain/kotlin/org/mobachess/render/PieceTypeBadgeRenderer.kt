package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import model.FigureColor
import org.mobachess.assets.GameAssets

/** Значок у левого основания модели не участвует во вводе и не закрывает лицо со статусами. */
class PieceTypeBadgeRenderer(private val assets: GameAssets) {
    fun draw(batch: SpriteBatch, body: String, side: FigureColor, anchor: Point, scale: Float, opacity: Float) {
        if (opacity <= 0f || scale <= 0f) return
        val spriteBody = PieceTypeBadgeLayout.spriteBody(body) ?: return
        val region = assets.regularSprite(spriteBody, side) ?: return
        val bounds = PieceTypeBadgeLayout.bounds(region.regionWidth, region.regionHeight, anchor, scale)
        val previous = batch.packedColor
        try {
            if (side == FigureColor.WHITE) batch.setColor(.10f, .13f, .16f, .85f * opacity)
            else batch.setColor(.80f, .76f, .65f, .90f * opacity)
            batch.draw(assets.pixel, anchor.x - 48f * scale, anchor.y + scale, 22f * scale, 28f * scale)
            batch.setColor(1f, 1f, 1f, opacity)
            batch.draw(region, bounds.x, bounds.y, bounds.width, bounds.height)
        } finally {
            batch.packedColor = previous
        }
    }
}

object PieceTypeBadgeLayout {
    data class Bounds(val x: Float, val y: Float, val width: Float, val height: Float)
    private val bodies = setOf("pawn", "knight", "bishop", "rook", "queen", "king")
    fun spriteBody(body: String): String? = body.lowercase().takeIf { it in bodies }
    fun bounds(sourceWidth: Int, sourceHeight: Int, anchor: Point, scale: Float): Bounds {
        val fit = minOf(18f / sourceWidth, 24f / sourceHeight) * scale
        val width = sourceWidth * fit
        val height = sourceHeight * fit
        return Bounds(anchor.x - 37f * scale - width / 2f, anchor.y + 3f * scale, width, height)
    }
}
