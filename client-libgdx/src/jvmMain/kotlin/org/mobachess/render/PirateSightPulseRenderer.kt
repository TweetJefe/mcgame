package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSquare
import org.mobachess.presentation.animation.OnlineSightPulseTimeline
import kotlin.math.atan2
import kotlin.math.hypot

/** Контур повторяет серверный радиус: три клетки, включая диагонали. */
class PirateSightPulseRenderer(private val assets: GameAssets) {
    private var altAge = 0f
    private var showingRange = false
    fun update(delta: Float, alt: Boolean) {
        showingRange = alt
        altAge = if (alt) altAge + delta.coerceAtLeast(0f) else 0f
    }
    fun draw(batch: SpriteBatch, geometry: BoardGeometry, state: ClientGameState, timeline: OnlineSightPulseTimeline) {
        timeline.active.forEach { pulse -> contour(batch, geometry, pulse.sight.square, pulse.radius, pulse.opacity) }
        if (showingRange) state.items.sights.filter { timeline.sightAlpha(it) > 0f }.forEach { sight ->
            contour(batch, geometry, sight.square, 3.5f, .35f)
            val age = altAge % 1.65f
            contour(batch, geometry, sight.square, (age / .9f).coerceIn(0f, 1f) * 3.5f,
                ((1.25f-age)/.35f).coerceIn(0f, 1f) * .75f)
        }
        batch.color = Color.WHITE
    }
    private fun contour(batch: SpriteBatch, geometry: BoardGeometry, square: OnlineSquare, radius: Float, opacity: Float) {
        if (radius <= 0f || opacity <= 0f) return
        val displayed = geometry.display(Position(square.row, square.column))
        val cx = displayed.column + .5f; val cy = displayed.row + .5f
        val x0 = (cx-radius).coerceAtLeast(0f); val x1 = (cx+radius).coerceAtMost(8f)
        val y0 = (cy-radius).coerceAtLeast(0f); val y1 = (cy+radius).coerceAtMost(8f)
        // Горизонтали проецируются прямо, боковые стороны — по измеренным рядам доски.
        val points = buildList {
            add(geometry.point(x0,y0)); add(geometry.point(x1,y0))
            for (row in 1..8) if (row.toFloat() > y0 && row.toFloat() < y1) add(geometry.point(x1,row.toFloat()))
            add(geometry.point(x1,y1)); add(geometry.point(x0,y1))
            for (row in 7 downTo 0) if (row.toFloat() > y0 && row.toFloat() < y1) add(geometry.point(x0,row.toFloat()))
        }
        points.indices.forEach { i ->
            val a=points[i]; val b=points[(i+1)%points.size]
            val dx=b.x-a.x; val dy=b.y-a.y
            val length=hypot(dx,dy); val angle=Math.toDegrees(atan2(dy,dx).toDouble()).toFloat()
            listOf(14f to .055f, 8f to .13f, 3f to .85f).forEach { (width, alpha) ->
                batch.setColor(.39f, .94f, .16f, alpha * opacity)
                batch.draw(assets.pixel,a.x,a.y-width/2,0f,width/2,length,width,1f,1f,angle,0,0,1,1,false,false)
            }
        }
    }
}
