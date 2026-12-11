package org.mobachess.presentation

import game.state.GameSnapshot
import org.mobachess.match.state.ClientGameState

/** Не складывает независимые заряды разных исполнителей и не пересчитывает серверные сроки. */
object LightningChargeIndicators {
    data class Stack(val casterId: Long, val count: Int, val casterHeroId: String?)

    fun local(state: GameSnapshot): Map<Long, List<Stack>> = state.lightning().charges().entries
        .filter { it.value.count() > 0 && state.pieces()[it.key.targetId()]?.position() != null }
        .groupBy { it.key.targetId() }
        .mapValues { (_, entries) -> entries.sortedBy { it.key.casterId() }.map { entry ->
            Stack(entry.key.casterId(), entry.value.count(), state.pieces()[entry.key.casterId()]?.hero()?.name)
        } }

    fun online(state: ClientGameState): Map<Long, List<Stack>> {
        val visible = state.pieces.associateBy { it.id }
        return state.lightning.charges.filter { it.count > 0 && it.targetId in visible }
            .groupBy { it.targetId.toLong() }
            .mapValues { (_, charges) -> charges.sortedBy { it.casterId }.map { charge ->
                Stack(charge.casterId.toLong(), charge.count, visible[charge.casterId]?.heroId)
            } }
    }
}
