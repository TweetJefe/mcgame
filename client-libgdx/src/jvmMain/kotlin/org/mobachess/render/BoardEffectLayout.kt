package org.mobachess.render

import model.Position

/** Высота эффекта задаётся его центром над основанием фигуры, с перспективой доски. */
object BoardEffectLayout {
    data class Bounds(val bottom: Point, val size: Float)
    fun stationary(geometry: BoardGeometry, square: Position, size: Float, height: Float): Bounds {
        val depth = BoardFigureLayout.depth(geometry.display(square).row.toFloat())
        val anchor = geometry.anchor(square)
        return Bounds(Point(anchor.x, anchor.y + (height - size / 2f) * depth), size * depth)
    }
    fun depth(geometry: BoardGeometry, square: Position) =
        BoardFigureLayout.depth(geometry.display(square).row.toFloat())
}
