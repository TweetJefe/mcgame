package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import model.FigureColor
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.OnlinePiece
import org.mobachess.presentation.animation.PocketWarriorAnimation
import org.mobachess.match.state.OnlineSide

/** На спрайте уже есть пешка. До её приземления заменяем обычную модель в том же слое. */
class PocketWarriorRenderer(private val assets: GameAssets) {
    private val sheets by lazy {
        PocketWarriorAnimation.paths.mapValues { (_, path) ->
            val texture = assets.textureOrNull(path) ?: return@mapValues null
            val grid = PocketWarriorAnimation.GRID
            TextureRegion.split(texture, texture.width / grid, texture.height / grid).flatMap { it.toList() }
        }
    }

    fun draw(batch: SpriteBatch, geometry: BoardGeometry, piece: OnlinePiece, frame: Int, opacity: Float): Boolean {
        val region = sheets[piece.side]?.getOrNull(frame) ?: return false
        if (opacity <= 0f) return true
        val color = if (piece.side == OnlineSide.WHITE) FigureColor.WHITE else FigureColor.BLACK
        val pawn = assets.regularSprite("pawn", color, pocketWarrior = true) ?: return false
        val square = Position(piece.position.row, piece.position.column)
        val anchor = geometry.anchor(square)
        val depth = BoardFigureLayout.depth(geometry.display(square).row.toFloat())
        val height = BoardFigureLayout.fit(pawn.regionWidth, pawn.regionHeight, depth,
            assets.boardHeightRatio(piece.body, color)).height
        // В последнем кадре 320×320 пешка занимает 167 пикселей, основание на 47 пикселей выше края.
        val scale = height / 167f * (.72f + .28f * ((frame - 5) / 5f).coerceIn(0f, 1f))
        val size = region.regionWidth * scale
        val saved = batch.packedColor
        batch.setColor(1f, 1f, 1f, opacity)
        batch.draw(region, anchor.x - size / 2f, anchor.y - 47f * scale, size, size)
        batch.packedColor = saved
        return true
    }
}
