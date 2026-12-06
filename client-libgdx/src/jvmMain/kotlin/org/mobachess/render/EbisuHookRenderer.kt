package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.EbisuHookPlan
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sin

/** Крюк на тонкой леске. Координаты цели приходят только из плана подтверждённого события. */
class EbisuHookRenderer(assets: GameAssets) {
    private val hook = assets.uiSprite(EbisuHookPlan.PATH)
    private val pixel = TextureRegion(assets.pixel)

    fun draw(batch: SpriteBatch, geometry: BoardGeometry, plan: EbisuHookPlan, age: Float) {
        val color = batch.packedColor
        try {
            val caster = geometry.anchor(plan.caster)
            val casterDepth = 1f - geometry.display(plan.caster).row * .027f
            val source = Point(caster.x + 30f * casterDepth, caster.y + 88f * casterDepth)
            val target = plan.targetPose(age, geometry)
            val contact = Point(target.anchor.x, target.anchor.y + 42f * target.depth)
            val flight = plan.flight(age)
            val returning = ((age - EbisuHookPlan.FLIGHT - EbisuHookPlan.CATCH - EbisuHookPlan.PULL) /
                EbisuHookPlan.RECOVER).coerceIn(0f, 1f)
            val attached = Point(MathUtils.lerp(source.x, contact.x, flight),
                MathUtils.lerp(source.y, contact.y, flight) + sin(flight * MathUtils.PI) * 16f)
            val tip = Point(MathUtils.lerp(attached.x, source.x, returning),
                MathUtils.lerp(attached.y, source.y, returning))
            val dx = tip.x - source.x
            val dy = tip.y - source.y
            val length = hypot(dx, dy)
            val angle = atan2(dy, dx) * MathUtils.radiansToDegrees
            val fade = 1f - returning
            val sag = if (flight < 1f) 8f * flight else 1.5f * (1f - plan.pull(age))
            var previous = source
            for (index in 1..16) {
                val t = index / 16f
                val next = Point(MathUtils.lerp(source.x, tip.x, t),
                    MathUtils.lerp(source.y, tip.y, t) - sin(t * MathUtils.PI) * sag)
                val segmentX = next.x - previous.x
                val segmentY = next.y - previous.y
                val segmentLength = hypot(segmentX, segmentY)
                val rotation = atan2(segmentY, segmentX) * MathUtils.radiansToDegrees
                batch.setColor(.16f, .20f, .18f, .8f * fade)
                batch.draw(pixel, previous.x, previous.y - 1.4f, 0f, 1.4f,
                    segmentLength, 2.8f, 1f, 1f, rotation)
                batch.setColor(.91f, .91f, .74f, fade)
                batch.draw(pixel, previous.x, previous.y - .6f, 0f, .6f,
                    segmentLength, 1.2f, 1f, 1f, rotation)
                previous = next
            }
            if (length < 2f) return
            val width = 46f * (casterDepth + target.depth) / 2f
            val height = width * hook.regionHeight / hook.regionWidth
            val eyeX = width * .085f
            val eyeY = height * .17f
            batch.setColor(1f, 1f, 1f, fade)
            batch.draw(hook, tip.x - eyeX, tip.y - eyeY, eyeX, eyeY,
                width, height, 1f, 1f, angle)
        } finally {
            batch.setPackedColor(color)
        }
    }
}
