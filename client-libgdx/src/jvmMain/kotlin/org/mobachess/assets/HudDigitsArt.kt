package org.mobachess.assets

/** Неравномерно расположенные цифры 0–9; общая высота сохраняет одну базовую линию. */
object HudDigitsArt {
    const val PATH = "art/environments/default/hud/icons/digits.png"
    const val TOP = 105
    const val HEIGHT = 314
    data class Glyph(val x: Int, val width: Int)
    val glyphs = listOf(
        Glyph(52,192), Glyph(270,117), Glyph(410,193), Glyph(618,184), Glyph(817,196),
        Glyph(1029,179), Glyph(1226,178), Glyph(1428,179), Glyph(1626,188), Glyph(1835,179)
    )
}
