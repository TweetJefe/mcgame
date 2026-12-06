package org.mobachess.render

/** Общий размер моделей локального и серверного экранов, без игровых правил. */
object BoardFigureLayout {
    data class Size(val width: Float, val height: Float)
    fun depth(displayRow: Float) = 1f-displayRow*.027f
    fun fit(sourceWidth: Int, sourceHeight: Int, scale: Float, heightRatio: Float): Size {
        val fit = minOf(85f*scale/sourceWidth,104f*scale*heightRatio/sourceHeight)
        return Size(sourceWidth*fit,sourceHeight*fit)
    }
}
