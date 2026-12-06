package org.mobachess.presentation.animation

import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.MathUtils
import game.heroes.lumeshard.LumeshardAbility
import game.history.GameEvent
import game.state.GameSnapshot
import model.Position
import org.mobachess.render.BoardGeometry
import org.mobachess.render.Point

object LumeshardAnimationArt {
    const val LASER_PATH = "art/animations/lumeshard/lumeshard_skill_sprite.png"
    const val PORTAL_PATH = "art/animations/lumeshard/lumeshard_ult_sprite.png"
    const val TELEPORT_SECONDS = 2.4f
    const val PORTAL_SECONDS = TELEPORT_SECONDS / 2f
}

data class PortalJourney(val pieceId: Long, val from: Position, val to: Position) {
    companion object {
        fun from(event: GameEvent): PortalJourney? {
            if (!event.isAbility(LumeshardAbility.TELEPORT)) return null
            val id = event.actorId() ?: return null
            val origin = event.from() ?: return null
            val destination = event.to() ?: return null
            return if (origin != destination) PortalJourney(id, origin, destination) else null
        }
    }
}

/** Два локальных движения относительно поверхности порталов; пролёта между клетками нет. */
class LumeshardTeleportAnimation(private val journey: PortalJourney) : PieceAnimation {
    override val pieceId = journey.pieceId
    override val destination = journey.to
    override val duration = LumeshardAnimationArt.TELEPORT_SECONDS

    override fun pose(age: Float, geometry: BoardGeometry): PiecePose {
        val time = age.coerceIn(0f, duration)
        val leaving = time < LumeshardAnimationArt.PORTAL_SECONDS
        val square = if (leaving) journey.from else journey.to
        val ground = geometry.anchor(square)
        val depth = 1f - geometry.display(square).row * .027f
        if (leaving) {
            val progress = ((time - .2f) / .8f).coerceIn(0f, 1f)
            val sink = 140f * depth * Interpolation.pow3In.apply(progress)
            val shrink = MathUtils.lerp(1f, .55f, Interpolation.smooth.apply(progress))
            val opacity = 1f - Interpolation.smooth.apply(((progress - .7f) / .3f).coerceIn(0f, 1f))
            return PiecePose(Point(ground.x, ground.y - sink), ground, -7f * progress, depth,
                opacity, shrink, sink > 0f)
        }
        val progress = ((time - 1.45f) / .5f).coerceIn(0f, 1f)
        val rise = Interpolation.smooth.apply(progress)
        val landing = Interpolation.smooth.apply(((time - 1.95f) / .25f).coerceIn(0f, 1f))
        val offset = if (time < 1.95f) MathUtils.lerp(-80f, 22f, rise) else 22f * (1f - landing)
        val opacity = Interpolation.smooth.apply((progress / .6f).coerceIn(0f, 1f))
        return PiecePose(Point(ground.x, ground.y + offset * depth), ground, 7f * (1f - rise), depth,
            opacity, MathUtils.lerp(.35f, 1f, rise), offset < 0f)
    }
}

class LumeshardTeleportAnimationFactory : AbilityAnimationFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): PieceAnimation? {
        val journey = PortalJourney.from(event) ?: return null
        if (after.pieces()[journey.pieceId]?.position() != journey.to) return null
        return LumeshardTeleportAnimation(journey)
    }
}

class LumeshardPortalFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? =
        createAll(event, before, after).firstOrNull()

    override fun createAll(event: GameEvent, before: GameSnapshot, after: GameSnapshot): List<SpriteEffect> {
        val journey = PortalJourney.from(event) ?: return emptyList()
        fun portal(square: Position, delay: Float) = SpriteEffect(square, LumeshardAnimationArt.PORTAL_SECONDS,
            size = 184f, heightOffset = 36f, fadeInSeconds = .06f, fadeOutSeconds = .14f,
            blendFrames = true, delaySeconds = delay)
        return listOf(portal(journey.from, 0f), portal(journey.to, LumeshardAnimationArt.PORTAL_SECONDS))
    }
}

data class DirectedBeam(val from: Position, val to: Position, val duration: Float = .8f)

fun interface DirectedBeamFactory {
    fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): DirectedBeam?
}

class LumeshardLaserFactory : DirectedBeamFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): DirectedBeam? {
        if (!event.isAbility(LumeshardAbility.LASER)) return null
        val from = event.from() ?: return null
        val to = event.to() ?: event.targetId()?.let { before.pieces()[it]?.position() } ?: return null
        return DirectedBeam(from, to)
    }
}

data class PlayingDirectedBeam(val beam: DirectedBeam, val age: Float = 0f)

class DirectedBeamTimeline(private val factory: DirectedBeamFactory) {
    private var source: Any? = null
    private var previous: GameSnapshot? = null
    var active: List<PlayingDirectedBeam> = emptyList()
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
            .filter { it.age < it.beam.duration } + state.events().drop(before.events().size)
            .mapNotNull { factory.create(it, before, state)?.let(::PlayingDirectedBeam) }
        previous = state
    }
}
