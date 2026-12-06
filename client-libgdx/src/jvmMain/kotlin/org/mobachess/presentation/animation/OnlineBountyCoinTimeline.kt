package org.mobachess.presentation.animation

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSquare

/** Монетка сопровождает серверную награду за метку, а не любое изменение кошелька. */
class OnlineBountyCoinTimeline {
    data class Playing(
        val rewardId: Long,val actorId: Int,var origin: OnlineSquare,val effectIds: Set<Long>,
        var age: Float=0f,var started: Boolean=false
    )
    private val playing = mutableListOf<Playing>()
    val active: List<Playing> get() = java.util.List.copyOf(playing)
    var startedCount = 0; private set
    private var primed = false
    private var matchId: String? = null
    private var version = -1L
    private var rewardHighWater = 0L
    private var eventHighWater = -1L

    fun reset() { primed=false;playing.clear() }

    fun accept(before: ClientGameState?,after: ClientGameState) {
        if(!primed || matchId!=after.matchId) {
            primed=true;matchId=after.matchId;version=after.version;playing.clear()
            rewardHighWater=after.economy.history.maxOfOrNull { it.id } ?: 0L
            eventHighWater=after.events.maxOfOrNull { it.id } ?: -1L
            return
        }
        if(after.version<=version) return
        val events=after.events.filter { it.id>eventHighWater }
        val captures=events.filter { it.canonicalKind=="MOVE" || it.kind.endsWith("CAPTURE") }
        val used=mutableSetOf<Long>()
        captures.forEach { capture ->
            val actorId=capture.actorId ?: return@forEach
            val victimId=capture.targetId ?: return@forEach
            // Последняя транзакция исключает старую награду той же пары после воскрешения.
            val reward=after.economy.history.lastOrNull {
                it.kind=="CAPTURE" && it.actorId==actorId && it.victimId==victimId && it.turn==capture.turnNumber
            } ?: return@forEach
            if(reward.id<=rewardHighWater || reward.bountyHalves<=0 || !used.add(reward.id)) return@forEach
            val current=after.pieces.firstOrNull { it.id==actorId }
            val prior=before?.pieces?.firstOrNull { it.id==actorId }
            val confirmedDeath=events.any { it.targetId==actorId && it.kind in setOf("CAPTURE","COUNTER_CAPTURE") }
            val origin=current?.position ?: if(prior!=null && confirmedDeath) {
                if(capture.canonicalKind=="MOVE") capture.to else prior.position
            } else null
            if(origin==null) return@forEach
            playing.add(Playing(reward.id,actorId,origin,events.filter { it.actorId==actorId }.map { it.id }.toSet()))
        }
        rewardHighWater=maxOf(rewardHighWater,after.economy.history.maxOfOrNull { it.id } ?: 0L)
        eventHighWater=maxOf(eventHighWater,after.events.maxOfOrNull { it.id } ?: -1L)
        version=after.version
    }

    fun update(delta: Float,movements: OnlineMoveTimeline,visuals: OnlineAbilityTimeline,state: ClientGameState?) {
        playing.forEach { coin ->
            if(!coin.started) {
                val moving=movements.active.any { it.piece.id==coin.actorId }
                val effect=visuals.active.any { it.event.id in coin.effectIds } || visuals.terrainActive.any { it.event.id in coin.effectIds }
                if(moving || effect) return@forEach
                state?.pieces?.firstOrNull { it.id==coin.actorId }?.let { coin.origin=it.position }
                coin.started=true;startedCount++
            }
            coin.age+=delta.coerceAtLeast(0f)
        }
        playing.removeAll { it.age>=BountyCoinAnimation.DURATION }
    }
}
