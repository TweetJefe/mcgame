package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils
import game.state.GameSnapshot
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.ChronomlinGrapplePlan
import org.mobachess.presentation.animation.ChronomlinGrappleTimeline
import kotlin.math.atan2
import kotlin.math.hypot

/** Гарпун летит первым; после попадания цепь сокращается вслед за позой исполнителя. */
class ChronomlinGrappleRenderer(assets: GameAssets) {
    private val timeline = ChronomlinGrappleTimeline()
    private val texture = assets.texture(ChronomlinGrapplePlan.PATH)
    private val frames = TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }
    // Первые четыре кадра пропущены. Цепь нарезается отдельно, чтобы звенья не растягивались на всю доску.
    private val heads = frames.subList(4, 8).map { TextureRegion(it, 72, 80, 184, 96) }
    private val chains = frames.subList(8, 12).map { TextureRegion(it, 0, 104, 256, 48) }

    fun update(session: Any, state: GameSnapshot, delta: Float) = timeline.update(session, state, delta)

    fun draw(batch: SpriteBatch, geometry: BoardGeometry) {
        val previousColor = batch.packedColor
        try {
            timeline.active.forEach { playing ->
                draw(batch, geometry, playing.plan, playing.age)
            }
        } finally {
            batch.setPackedColor(previousColor)
        }
    }
    fun draw(batch: SpriteBatch, geometry: BoardGeometry, plan: ChronomlinGrapplePlan, age: Float) {
        val previousColor = batch.packedColor
        try {
            val pose = plan.casterPose(age, geometry)
            val targetGround = geometry.anchor(plan.target)
            val targetDepth = 1f - geometry.display(plan.target).row * .027f
            val from = Point(pose.anchor.x, pose.anchor.y + 38f * pose.depth)
            val origin = geometry.anchor(plan.origin)
            val originDepth = 1f - geometry.display(plan.origin).row * .027f
            val t = plan.flightProgress(age)
            val tip = Point(MathUtils.lerp(origin.x, targetGround.x, t),
                MathUtils.lerp(origin.y + 38f * originDepth, targetGround.y + 42f * targetDepth, t))
            val dx = tip.x - from.x
            val dy = tip.y - from.y
            val length = hypot(dx, dy)
            if (length < 1f) return
            val angle = atan2(dy, dx) * MathUtils.radiansToDegrees
            val depth = (pose.depth + targetDepth) / 2
            val fade = ((ChronomlinGrapplePlan.DURATION - age) / .07f).coerceIn(0f, 1f)
            batch.setColor(1f, 1f, 1f, fade)
            val chainIndex = if (t < 1f) 0 else
                (((age - ChronomlinGrapplePlan.FLIGHT_SECONDS) / ChronomlinGrapplePlan.PULL_SECONDS) * chains.size)
                    .toInt().coerceIn(chains.indices)
            val segment = 64f * depth
            val chainHeight = 12f * depth
            var offset = 0f
            while (offset < length) {
                val width = minOf(segment, length - offset)
                batch.draw(chains[chainIndex], from.x + dx / length * offset,
                    from.y + dy / length * offset - chainHeight / 2, 0f, chainHeight / 2,
                    width, chainHeight, 1f, 1f, angle)
                offset += width
            }
            val headIndex = if (t < 1f) (t * 3).toInt().coerceIn(0, 2)
                else if (age < ChronomlinGrapplePlan.FLIGHT_SECONDS + .07f) 3 else 2
            val width = 72f * depth
            val height = width * 96f / 184f
            val tipX = width * 172f / 184f
            batch.draw(heads[headIndex], tip.x - tipX, tip.y - height / 2,
                tipX, height / 2, width, height, 1f, 1f, angle)
        } finally { batch.setPackedColor(previousColor) }
    }

}
