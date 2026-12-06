package org.mobachess.presentation.animation

import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.MathUtils
import game.heroes.chronomlin.ChronomlinAbility
import game.history.GameEvent
import game.state.GameSnapshot
import model.Position
import org.mobachess.render.BoardGeometry
import org.mobachess.render.Point

/** Единые фазы гарпуна и движения фигуры; новые игровые координаты уже подтверждены движком. */
data class ChronomlinGrapplePlan(
    val pieceId: Long,
    val origin: Position,
    val target: Position,
    val landing: Position
) {
    fun flightProgress(age: Float): Float = (age / FLIGHT_SECONDS).coerceIn(0f, 1f)
    fun pullProgress(age: Float): Float =
        Interpolation.smooth.apply(((age - FLIGHT_SECONDS) / PULL_SECONDS).coerceIn(0f, 1f))

    fun casterPose(age: Float, geometry: BoardGeometry): PiecePose {
        val t = pullProgress(age)
        val from = geometry.anchor(origin)
        val to = geometry.anchor(landing)
        val point = Point(MathUtils.lerp(from.x, to.x, t), MathUtils.lerp(from.y, to.y, t))
        val depth = MathUtils.lerp(1f - geometry.display(origin).row * .027f,
            1f - geometry.display(landing).row * .027f, t)
        return PiecePose(point, point, 0f, depth)
    }

    companion object {
        const val PATH = "art/animations/chronomlin/chrono_skill_sprite.png"
        const val FLIGHT_SECONDS = .22f
        const val PULL_SECONDS = .38f
        const val DURATION = FLIGHT_SECONDS + PULL_SECONDS

        fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): ChronomlinGrapplePlan? {
            if (!event.isAbility(ChronomlinAbility.GRAPPLE)) return null
            val id = event.actorId() ?: return null
            val origin = event.from() ?: return null
            val target = before.pieces()[event.targetId()]?.position() ?: event.to() ?: return null
            val landing = after.pieces()[id]?.position() ?: return null
            if (origin == landing) return null
            return ChronomlinGrapplePlan(id, origin, target, landing)
        }
    }
}

class ChronomlinGrappleAnimation(private val plan: ChronomlinGrapplePlan) : PieceAnimation {
    override val pieceId: Long = plan.pieceId
    override val destination: Position = plan.landing
    override val duration: Float = ChronomlinGrapplePlan.DURATION
    override fun pose(age: Float, geometry: BoardGeometry): PiecePose = plan.casterPose(age, geometry)
}

data class PlayingChronomlinGrapple(val plan: ChronomlinGrapplePlan, val age: Float = 0f)

class ChronomlinGrappleTimeline {
    private var source: Any? = null
    private var previous: GameSnapshot? = null
    var active: List<PlayingChronomlinGrapple> = emptyList()
        private set

    fun update(session: Any, state: GameSnapshot, delta: Float) {
        val before = previous
        if (source !== session || before == null || state.events().size < before.events().size) {
            source = session
            previous = state
            active = emptyList()
            return
        }
        active = active.map { it.copy(age = it.age + delta.coerceAtLeast(0f)) }
            .filter { it.age < ChronomlinGrapplePlan.DURATION && state.pieces()[it.plan.pieceId]?.position() == it.plan.landing } +
            state.events().drop(before.events().size).mapNotNull {
                ChronomlinGrapplePlan.create(it, before, state)?.let(::PlayingChronomlinGrapple)
            }
        previous = state
    }
}
