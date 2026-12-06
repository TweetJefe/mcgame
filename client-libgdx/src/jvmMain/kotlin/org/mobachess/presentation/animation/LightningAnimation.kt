package org.mobachess.presentation.animation

import game.heroes.zeus.LightningState
import game.heroes.zeus.ZeusAbility
import game.history.GameEvent
import game.state.GameSnapshot
import game.state.PieceState
import model.Position
import kotlin.random.Random

enum class LightningPlane { GROUND, SKY }

data class LightningBeam(
    val from: Position?,
    val to: Position,
    val targetId: Long,
    val plane: LightningPlane,
    val delay: Float,
    val duration: Float,
    val victimUntilImpact: PieceState? = null
) {
    companion object {
        const val TRAVEL_SECONDS = .06f
    }
}

fun interface LightningPlanFactory {
    fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): List<LightningBeam>
}

/** Маршрут цепи принадлежит движку; визуальная случайность ульты не расходует игровой генератор. */
class ZeusLightningPlanFactory : LightningPlanFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): List<LightningBeam> {
        if (!event.isAbility(ZeusAbility.CHAIN_LIGHTNING) && !event.isAbility(ZeusAbility.THUNDERSTORM)) return emptyList()
        val actorId = event.actorId() ?: return emptyList()
        if (event.isAbility(ZeusAbility.CHAIN_LIGHTNING)) {
            var previous = event.from() ?: before.pieces()[actorId]?.position() ?: return emptyList()
            val effects = after.events().dropWhile { it.sequence() <= event.sequence() }
                .takeWhile { it.kind() != GameEvent.Kind.ABILITY_USED }
                .filter { it.legacyKind() == GameEvent.Kind.LIGHTNING_HIT && it.actorId() == actorId }
            return effects.mapIndexedNotNull { index, hit ->
                val target = hit.to() ?: return@mapIndexedNotNull null
                val id = hit.targetId() ?: return@mapIndexedNotNull null
                LightningBeam(previous, target, id, LightningPlane.GROUND, index * .15f, .29f)
                    .also { previous = target }
            }
        }
        // В одном кадре песочницы могут подтвердиться и заряд, и ульта: читаем пул именно перед этим кастом.
        val prefix = after.events().takeWhile { it.sequence() < event.sequence() }
        val charges = LightningState.fromHistory(prefix, after.heroRules().zeus())
        val targets = charges.charges().keys.filter { it.casterId() == actorId }.sortedBy { it.targetId() }
            .mapNotNull { key ->
                val square = before.pieces()[key.targetId()]?.position()
                    ?: after.pieces()[key.targetId()]?.position()
                    ?: charges.pulses().lastOrNull { it.targetId() == key.targetId() && it.casterId() == actorId }?.square()
                square?.let { key.targetId() to it }
            }
        if (targets.isEmpty()) return emptyList()
        val capturedIds = after.events().dropWhile { it.sequence() <= event.sequence() }
            .takeWhile { it.kind() != GameEvent.Kind.ABILITY_USED }
            .filter { it.legacyKind() == GameEvent.Kind.LIGHTNING_CAPTURE && it.actorId() == actorId }
            .mapNotNull { it.targetId() }.toSet()
        val random = Random((event.sequence() * 31L + actorId).toInt())
        val shuffled = targets.shuffled(random)
        val result = mutableListOf<LightningBeam>()
        val pairFirst = random.nextBoolean()
        var offset = 0
        var delay = 0f
        var group = 0
        while (offset < shuffled.size) {
            val pair = when (group) { 0 -> pairFirst; 1 -> !pairFirst; else -> random.nextBoolean() }
            val count = if (pair && shuffled.size > 2 && shuffled.size - offset >= 2) 2 else 1
            val duration = .22f + random.nextFloat() * .12f
            repeat(count) {
                val (id, square) = shuffled[offset++]
                val victim = after.pieces()[id]?.takeIf { id in capturedIds && it.isRemoved }
                    ?.let { it.placed(square, it.type()) }
                result += LightningBeam(null, square, id, LightningPlane.SKY, delay, duration, victim)
            }
            // Группы не перекрываются: три заряженные фигуры не получат все вспышки одновременно.
            delay += duration + .04f + random.nextFloat() * .08f
            group++
        }
        return result
    }

    companion object {
        const val PATH = "art/animations/zeus/zues_sprite.png"
    }
}

data class PlayingLightning(val beam: LightningBeam, val age: Float = 0f) {
    val localAge: Float get() = age - beam.delay
    val visible: Boolean get() = localAge >= 0f && localAge < beam.duration
}

class LightningTimeline(private val factory: LightningPlanFactory = ZeusLightningPlanFactory()) {
    private var source: Any? = null
    private var previous: GameSnapshot? = null
    var active: List<PlayingLightning> = emptyList()
        private set

    /** Жертва остаётся только на экране до попадания её собственного разряда, включая ожидание группы. */
    fun retainedPieces(): List<PieceState> = active.mapNotNull { playing ->
        playing.beam.victimUntilImpact?.takeIf { playing.localAge < LightningBeam.TRAVEL_SECONDS }
    }.distinctBy { it.id() }

    fun update(session: Any, state: GameSnapshot, delta: Float) {
        val before = previous
        if (source !== session || before == null || state.events().size < before.events().size) {
            source = session
            previous = state
            active = emptyList()
            return
        }
        active = active.map { it.copy(age = it.age + delta.coerceAtLeast(0f)) }
            .filter { it.localAge < it.beam.duration } + state.events().drop(before.events().size)
            .flatMap { factory.create(it, before, state).map(::PlayingLightning) }
        previous = state
    }
}
