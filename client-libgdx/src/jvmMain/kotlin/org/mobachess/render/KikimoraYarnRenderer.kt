package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils
import game.state.GameSnapshot
import game.visibility.VisibilityRules
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.KikimoraYarnTimeline
import org.mobachess.presentation.animation.SpriteFrameSample
import org.mobachess.presentation.animation.YarnLeg
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Четыре витка разделены на передние и задние участки относительно модели фигуры. */
class KikimoraYarnRenderer(private val assets: GameAssets) {
    private val timeline = KikimoraYarnTimeline()
    private val blender = SpriteFrameBlender()
    private val texture = assets.texture(YarnLeg.PATH)
    private val frames = TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }

    fun update(session: Any, state: GameSnapshot, delta: Float) = timeline.update(session, state, delta)

    fun drawWraps(batch: SpriteBatch, state: GameSnapshot, geometry: BoardGeometry, front: Boolean) {
        val previousColor = batch.packedColor
        try {
            timeline.active.forEach { playing -> playing.legs.forEach legLoop@{ leg ->
                val growth = leg.wrapping(playing.age)
                if (growth <= 0f || leg.opacity(playing.age) <= 0f) return@legLoop
                val piece = state.pieces()[leg.targetId] ?: return@legLoop
                if (piece.position() == null || !piece.isStunned || !VisibilityRules.pieceVisible(state, piece)) return@legLoop
                val region = assets.sprite(piece) ?: return@legLoop
                drawWrap(batch, geometry, leg, playing.age, region, piece.position(), assets.boardHeightRatio(piece), front)
            } }
        } finally { batch.setPackedColor(previousColor) }
    }

    fun drawWrap(batch: SpriteBatch, geometry: BoardGeometry, leg: YarnLeg, age: Float,
                 region: TextureRegion, square: model.Position, heightRatio: Float, front: Boolean) {
        val growth = leg.wrapping(age)
        if(growth <= 0f || leg.opacity(age) <= 0f) return
        val previousColor = batch.packedColor
        try {
            val point = geometry.anchor(square)
            val depth = 1f - geometry.display(square).row * .027f
            val fit = minOf(85f * depth / region.regionWidth,
                104f * depth * heightRatio / region.regionHeight)
            val height = region.regionHeight * fit
            val radius = region.regionWidth * fit * .48f
            val center = point.x + region.regionWidth * fit * (.5f - assets.spriteAnchorX(region))
            val steps = 128
            fun pointAt(t: Float): Point {
                val angle = t * PI.toFloat() * 8
                return Point(center + cos(angle) * radius,
                    point.y + height * (.18f + .65f * t) + sin(angle) * radius * .18f)
            }
            val last = growth * steps
            for (index in 0 until kotlin.math.ceil(last).toInt()) {
                val a = index.toFloat() / steps
                val b = minOf(index + 1f, last) / steps
                val mid = (a + b) * .5f * PI.toFloat() * 8
                if ((sin(mid) >= 0f) != front) continue
                val start = pointAt(a); val end = pointAt(b)
                line(batch, start, end, 5.5f * depth, .17f * leg.opacity(age))
                line(batch, start, end, 1.8f * depth, .95f * leg.opacity(age))
            }
        } finally { batch.setPackedColor(previousColor) }
    }

    private fun line(batch: SpriteBatch, from: Point, to: Point, width: Float, alpha: Float) {
        val dx = to.x - from.x; val dy = to.y - from.y
        batch.setColor(.36f, .91f, .81f, alpha)
        batch.draw(assets.pixel, from.x, from.y - width / 2, 0f, width / 2,
            hypot(dx, dy) + .35f, width, 1f, 1f, atan2(dy, dx) * MathUtils.radiansToDegrees,
            0, 0, 1, 1, false, false)
    }

    fun drawFlight(batch: SpriteBatch, state: GameSnapshot, geometry: BoardGeometry) {
        val previousColor = batch.packedColor
        try {
            timeline.active.forEach { playing -> playing.legs.forEach legLoop@{ leg ->
                if (playing.age < leg.delay || playing.age >= leg.delay + YarnLeg.FLIGHT) return@legLoop
                val piece = state.pieces()[leg.targetId] ?: return@legLoop
                if (piece.position() == null || !VisibilityRules.pieceVisible(state, piece)) return@legLoop
                drawFlight(batch, geometry, leg, playing.age)
            } }
        } finally { batch.setPackedColor(previousColor) }
    }

    fun drawFlight(batch: SpriteBatch, geometry: BoardGeometry, leg: YarnLeg, age: Float) {
        if(age < leg.delay || age >= leg.delay + YarnLeg.FLIGHT) return
        val previousColor = batch.packedColor
        try {
            val t = leg.flight(age)
            val from = geometry.anchor(leg.from); val to = geometry.anchor(leg.square)
            val depth = 1f - geometry.display(leg.square).row * .027f
            val x = MathUtils.lerp(from.x, to.x, t)
            val y = MathUtils.lerp(from.y, to.y, t) + 42f * depth + sin(PI * t).toFloat() * 18f
            val size = 72f * depth
            val sample = SpriteFrameSample.interpolated(t, 13)
            val angle = atan2(to.y - from.y, to.x - from.x) * MathUtils.radiansToDegrees + 180f
            batch.setColor(1f, 1f, 1f, 1f)
            blender.draw(batch, frames[sample.current], frames[sample.next], sample.blend) {
                batch.draw(frames[sample.current], x - size / 2, y - size / 2, size / 2, size / 2,
                    size, size, 1f, 1f, angle)
            }
        } finally { batch.setPackedColor(previousColor) }
    }

    fun dispose() = blender.dispose()
}
