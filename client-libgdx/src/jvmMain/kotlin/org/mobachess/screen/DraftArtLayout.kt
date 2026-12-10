package org.mobachess.screen

import com.badlogic.gdx.math.Rectangle

data class DraftArtStep(val white: Boolean, val ban: Boolean)

/** Координаты в текстуре draft.png (1672 × 941), до преобразования в координаты сцены. */
object DraftArtLayout {
    const val PATH = "art/environments/default/foregrounds/draft.png"
    val roles = listOf("PAWN", "BISHOP", "KNIGHT", "ROOK")
    private const val SX = 1600f / 1672f
    private const val SY = 900f / 941f
    fun rect(x: Float, top: Float, width: Float, height: Float) =
        Rectangle(x * SX, (941f - top - height) * SY, width * SX, height * SY)

    const val KNIGHT_SLOTS = 5
    const val KNIGHT_STRIP_WIDTH = 180
    fun knightStripX(index: Int) = 153 + index * KNIGHT_STRIP_WIDTH

    fun gallery(row: Int, index: Int): Rectangle {
        val x = when (roles[row]) {
            "PAWN" -> 159f + index * 157f
            "KNIGHT" -> knightStripX(index) + 43f
            else -> 255f + index * 200f
        }
        val top = listOf(180f, 345f, 498f, 650f)[row]
        val height = if (row == 0) 108f else 100f
        return rect(x, top, 94f, height)
    }

    // В исходном рисунке рамки соседних шагов перекрываются по высоте.
    // Рамку и узкую горизонтальную перемычку выбираем из текстуры отдельно.
    data class Branch(
        val x: Int, val top: Int, val width: Int, val height: Int, val nodeY: Int,
        val openingX: Float, val openingTop: Float, val openingWidth: Float, val openingHeight: Float
    )
    private val whiteBan = Branch(1234, 436, 120, 41, 455, 1241f, 449f, 106f, 16f)
    private val blackBan = Branch(1440, 394, 124, 42, 414, 1447f, 406f, 110f, 16f)
    private val whitePick = Branch(1183, 215, 180, 63, 245, 1194f, 230f, 158f, 36f)
    private val blackPick = Branch(1432, 159, 184, 67, 190, 1442f, 174f, 161f, 39f)

    fun branch(step: DraftArtStep) = when {
        step.ban -> if (step.white) whiteBan else blackBan
        step.white -> whitePick
        else -> blackPick
    }
}
