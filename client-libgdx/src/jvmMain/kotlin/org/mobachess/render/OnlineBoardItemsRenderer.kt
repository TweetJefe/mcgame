package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.OnlineBoardItem
import org.mobachess.match.state.ClientGameState

/** Рисует только предметы из разрешённой сервером проекции. Скрытые Sight сюда не приходят. */
class OnlineBoardItemsRenderer(private val assets: GameAssets) {
    fun draw(batch: SpriteBatch, geometry: BoardGeometry, state: ClientGameState, foreground: Boolean = false, opacity: (OnlineBoardItem) -> Float = { 1f }) {
        val models = state.items.branches.map { "WITHERED_BRANCH" to it } +
            state.items.sights.map { "PIRATES_SIGHT" to it }
        models.sortedByDescending { geometry.display(Position(it.second.square.row, it.second.square.column)).row }
            .forEach { (id, item) ->
                val sprite = assets.boardItem(id) ?: return@forEach
                val anchor = geometry.anchor(Position(item.square.row, item.square.column))
                val underPiece = id == "PIRATES_SIGHT" && state.pieces.any { it.position == item.square }
                if (underPiece != foreground) return@forEach
                val height = if (underPiece) 48f else if (id == "PIRATES_SIGHT") 74f else 86f
                val width = height * sprite.regionWidth / sprite.regionHeight
                val offset = if (underPiece) 27f else 0f
                val alpha = if (id == "PIRATES_SIGHT") opacity(item) * (if (item.owner != state.viewerSide) .55f else 1f) else 1f
                if (alpha <= 0f) return@forEach
                batch.setColor(1f, 1f, 1f, alpha)
                batch.draw(sprite, anchor.x + offset - width / 2, anchor.y - if (underPiece) 9f else 0f, width, height)
            }
        batch.color = Color.WHITE
    }
}

