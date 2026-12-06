package org.mobachess.screen

import com.badlogic.gdx.math.Rectangle

/** Координаты внутренних проёмов рамок исходного draft.png (1672 × 941). */
object DraftArtLayout {
    const val PATH = "art/environments/default/foregrounds/draft.png"
    val roles = listOf("PAWN", "BISHOP", "KNIGHT", "ROOK")
    private const val SX = 1600f / 1672f
    private const val SY = 900f / 941f
    fun rect(x: Float, top: Float, width: Float, height: Float) =
        Rectangle(x * SX, (941f - top - height) * SY, width * SX, height * SY)

    fun gallery(row: Int, index: Int): Rectangle {
        val x = if (row == 0) 159f + index * 157f else 255f + index * 200f
        val top = listOf(180f, 345f, 498f, 650f)[row]
        val height = if (row == 0) 108f else 100f
        return rect(x, top, 94f, height)
    }

    fun branch(index: Int): Rectangle {
        val specs = listOf(
            floatArrayOf(1241f, 91f, 106f, 17f), floatArrayOf(1447f, 131f, 110f, 18f),
            floatArrayOf(1442f, 174f, 161f, 39f), floatArrayOf(1194f, 230f, 158f, 36f),
            floatArrayOf(1194f, 290f, 158f, 38f), floatArrayOf(1442f, 345f, 161f, 36f),
            floatArrayOf(1447f, 406f, 110f, 16f), floatArrayOf(1241f, 449f, 106f, 16f),
            floatArrayOf(1194f, 490f, 158f, 35f), floatArrayOf(1442f, 536f, 161f, 34f),
            floatArrayOf(1442f, 596f, 161f, 34f), floatArrayOf(1194f, 643f, 158f, 35f),
            floatArrayOf(1244f, 703f, 104f, 15f), floatArrayOf(1447f, 739f, 110f, 16f),
            floatArrayOf(1194f, 778f, 158f, 35f), floatArrayOf(1442f, 831f, 161f, 35f)
        )
        val r = specs[index]
        return rect(r[0], r[1], r[2], r[3])
    }
}
