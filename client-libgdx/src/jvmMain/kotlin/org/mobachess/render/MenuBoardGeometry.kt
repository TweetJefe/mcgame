package org.mobachess.render

/** Центры начальных клеток измерены по пересечениям пользовательской сетки на Main_menu_4k.png. */
class MenuBoardGeometry {
    private val openingRows = mapOf(
        0 to listOf(Point(804.432f, 524.607f), Point(848.987f, 501.135f), Point(896.775f, 475.959f),
            Point(945.555f, 450.260f), Point(992.729f, 425.407f), Point(1043.077f, 398.883f),
            Point(1093.311f, 372.417f), Point(1143.235f, 346.116f)),
        1 to listOf(Point(855.286f, 549.967f), Point(899.850f, 526.885f), Point(948.027f, 501.931f),
            Point(996.342f, 476.906f), Point(1043.547f, 452.455f), Point(1093.337f, 426.665f),
            Point(1143.833f, 400.510f), Point(1194.450f, 374.293f)),
        6 to listOf(Point(1095.237f, 669.627f), Point(1139.017f, 647.970f), Point(1188.199f, 623.640f),
            Point(1233.399f, 601.281f), Point(1279.925f, 578.265f), Point(1326.187f, 555.380f),
            Point(1377.076f, 530.206f), Point(1430.133f, 503.959f)),
        7 to listOf(Point(1138.931f, 691.417f), Point(1183.118f, 670.297f), Point(1233.113f, 646.400f),
            Point(1278.264f, 624.820f), Point(1325.224f, 602.374f), Point(1371.333f, 580.336f),
            Point(1422.902f, 555.687f), Point(1477.083f, 529.790f))
    )

    /** Точка основания фигуры, без дополнительных экранных смещений. */
    fun pieceAnchor(file: Int, rank: Int): Point =
        openingRows[rank]?.get(file) ?: point(file + .5f, rank + .5f)

    /** Общая проекция для центрального предпросмотра героя, восстановленная по той же сетке. */
    fun point(file: Float, rank: Float): Point {
        val divisor = -.007496027f * file + .009524818f * rank + 1f
        return Point((39.99154f * file + 58.70712f * rank + 755.5444f) / divisor,
            (-28.38329f * file + 30.26913f * rank + 525.3817f) / divisor)
    }
}
