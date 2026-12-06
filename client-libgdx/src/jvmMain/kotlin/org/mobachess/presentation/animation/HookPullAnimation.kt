package org.mobachess.presentation.animation

import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.MathUtils
import game.heroes.pudge.PudgeAbility
import game.history.GameEvent
import game.state.GameSnapshot
import model.Position
import org.mobachess.render.BoardGeometry
import org.mobachess.render.Point

/** Фазы удочки и движения цели используют одну подтверждённую траекторию. */
data class EbisuHookPlan(val targetId: Long, val caster: Position, val origin: Position, val landing: Position) {
    fun flight(age: Float): Float = (age / FLIGHT).coerceIn(0f, 1f)
    fun pull(age: Float): Float =
        Interpolation.smooth.apply(((age - FLIGHT - CATCH) / PULL).coerceIn(0f, 1f))

    fun targetPose(age: Float, geometry: BoardGeometry): PiecePose {
        val progress = pull(age)
        val from = geometry.anchor(origin)
        val to = geometry.anchor(landing)
        val ground = Point(MathUtils.lerp(from.x, to.x, progress), MathUtils.lerp(from.y, to.y, progress))
        val depth = MathUtils.lerp(1f - geometry.display(origin).row * .027f,
            1f - geometry.display(landing).row * .027f, progress)
        return PiecePose(ground, ground, 0f, depth)
    }

    companion object {
        const val PATH = "art/animations/ebisu/hook.png"
        const val FLIGHT = .38f
        const val CATCH = .1f
        const val PULL = .65f
        const val RECOVER = .12f
        const val DURATION = FLIGHT + CATCH + PULL + RECOVER

        fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): EbisuHookPlan? {
            if (!event.isAbility(PudgeAbility.HOOK)) return null
            val target = event.targetId() ?: return null
            val caster = event.from() ?: before.pieces()[event.actorId()]?.position() ?: return null
            val from = before.pieces()[target]?.position() ?: return null
            val to = after.pieces()[target]?.position() ?: return null
            return EbisuHookPlan(target, caster, from, to)
        }
    }
}

class EbisuHookAnimation(private val plan: EbisuHookPlan) : PieceAnimation {
    override val pieceId = plan.targetId
    override val destination = plan.landing
    override val duration = EbisuHookPlan.DURATION
    override fun pose(age: Float, geometry: BoardGeometry) = plan.targetPose(age, geometry)
}

class HookPullAnimationFactory : AbilityAnimationFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): PieceAnimation? =
        EbisuHookPlan.create(event, before, after)?.let(::EbisuHookAnimation)
}

class EbisuHookTimeline {
    data class Playing(val plan: EbisuHookPlan, var age: Float = 0f)
    private var source: Any? = null
    private var previous: GameSnapshot? = null
    private val playing = mutableListOf<Playing>()
    val active: List<Playing> get() = playing

    fun update(session: Any, state: GameSnapshot, delta: Float) {
        val before = previous
        if (source !== session || before == null || state.events().size < before.events().size) {
            source = session; previous = state; playing.clear(); return
        }
        playing.forEach { it.age += delta.coerceAtLeast(0f) }
        playing.removeAll { it.age >= EbisuHookPlan.DURATION ||
            state.pieces()[it.plan.targetId]?.position() != it.plan.landing }
        state.events().drop(before.events().size).forEach { event ->
            EbisuHookPlan.create(event, before, state)?.let { plan ->
                playing.removeAll { it.plan.targetId == plan.targetId }
                playing.add(Playing(plan))
            }
        }
        previous = state
    }
}
