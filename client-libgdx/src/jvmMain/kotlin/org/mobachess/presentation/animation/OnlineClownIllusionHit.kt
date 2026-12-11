package org.mobachess.presentation.animation

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineEvent

/** Использует только опубликованные ID и координаты; не ищет оригинал скрытой иллюзии. */
object OnlineClownIllusionHit {
    fun create(event: OnlineEvent, before: ClientGameState?, after: ClientGameState,
               newEvents: List<OnlineEvent>): OnlineAbilityTimeline.TerrainPlaying? {
        val from = event.from ?: return null
        val to = event.to ?: return null
        val attacker = after.pieces.firstOrNull { it.id == event.actorId } ?: return null
        val illusion = after.pieces.firstOrNull { it.id == event.targetId } ?: return null
        if (from == to || attacker.position != from || illusion.position != to ||
            before?.pieces?.firstOrNull { it.id == attacker.id }?.position != from || newEvents.none {
                it.id < event.id && it.canonicalKind == "MOVE" && it.abilityId == null &&
                    it.actorId == event.actorId && it.turnNumber == event.turnNumber && it.from == from && it.to == to
            }) return null
        return OnlineAbilityTimeline.TerrainPlaying(event, ClownIllusionHitAnimation.EFFECT, attacker, from, to,
            emptyList(), subjects = listOf(attacker, illusion), resultingSubjects = listOf(attacker, illusion))
    }

    fun isCurrent(effect: OnlineAbilityTimeline.TerrainPlaying, state: ClientGameState): Boolean =
        state.pieces.any { it.id == effect.event.actorId && it.position == effect.origin } &&
            state.pieces.any { it.id == effect.event.targetId && it.position == effect.destination }
}
