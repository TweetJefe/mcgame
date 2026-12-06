package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import org.mobachess.assets.GameAssets

/** Подписи лежат на ободе; фигуры, эффекты и HUD сохраняют свой порядок отрисовки. */
class BoardCoordinatesRenderer(private val assets: GameAssets) {
    private val cream = Color.valueOf("F4D9A0")
    private val shadow = Color(.06f, .05f, .04f, .95f)
    private val glyphs = GlyphLayout()
    fun draw(batch: SpriteBatch, geometry: BoardGeometry) {
        val font = assets.small
        val previousColor = Color(font.color)
        val scaleX = font.data.scaleX
        val scaleY = font.data.scaleY
        val batchColor = batch.packedColor
        try {
            font.data.setScale(scaleX * .85f, scaleY * .85f)
            batch.setColor(1f, 1f, 1f, 1f)
            BoardCoordinatesLayout.labels(geometry).forEach { label ->
                glyphs.setText(font, label.text)
                val x = label.center.x - glyphs.width / 2f
                val y = label.center.y + glyphs.height / 2f
                font.color = shadow
                font.draw(batch, label.text, x + 1f, y - 1f)
                font.color = cream
                font.draw(batch, label.text, x, y)
            }
        } finally {
            font.data.setScale(scaleX, scaleY)
            font.color = previousColor
            batch.packedColor = batchColor
        }
    }
}

object BoardCoordinatesLayout {
    enum class Edge { LEFT, RIGHT, NEAR, FAR }
    data class Label(val text: String, val center: Point, val edge: Edge)
    fun labels(geometry: BoardGeometry): List<Label> = buildList {
        for (index in 0..7) {
            val rank = if (geometry.flipped) 8 - index else index + 1
            add(Label(rank.toString(), geometry.point(-.22f, index + .5f), Edge.LEFT))
            add(Label(rank.toString(), geometry.point(8.22f, index + .5f), Edge.RIGHT))
            val file = ('a' + if (geometry.flipped) 7 - index else index).toString()
            add(Label(file, geometry.point(index + .5f, -.12f), Edge.NEAR))
            add(Label(file, geometry.point(index + .5f, 8.28f), Edge.FAR))
        }
    }
}
