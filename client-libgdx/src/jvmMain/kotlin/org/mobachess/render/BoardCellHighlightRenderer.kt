package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import model.Position
import org.mobachess.assets.GameAssets

/** Полупрозрачная заливка совпадает с перспективой клетки при любой стороне доски. */
class BoardCellHighlightRenderer(private val assets: GameAssets) {
    private val vertices = FloatArray(20)
    fun draw(batch: SpriteBatch, geometry: BoardGeometry, square: Position, color: Color) {
        val corners = geometry.corners(square)
        val packed = color.toFloatBits()
        corners.forEachIndexed { index, point ->
            val offset = index*5
            vertices[offset] = point.x
            vertices[offset+1] = point.y
            vertices[offset+2] = packed
            vertices[offset+3] = if(index==0 || index==3) 0f else 1f
            vertices[offset+4] = if(index<2) 1f else 0f
        }
        batch.draw(assets.pixel,vertices,0,vertices.size)
    }
}
