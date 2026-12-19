package org.mobachess.transport.game

import org.mobachess.match.state.*
import org.mobachess.presentation.animation.OnlineClownSplit
import org.mobachess.presentation.animation.OnlineFinalEvents

/** Согласованный final_five_demo; новые жизни и случайные формы читаются из снимка. */
object FinalFiveDemo {
    data class Cast(val piece: Int, val ability: String, val target: OnlineSquare? = null, val destination: OnlineSquare? = null, val borrowed: Boolean = false)
    val casts = mapOf(
        1 to Cast(3, "DISPLACE", OnlineSquare(1,3), OnlineSquare(2,3)),
        2 to Cast(7, "sunwukong.shapeshift"),
        3 to Cast(3, "COPY_SPELL", OnlineSquare(5,6)),
        4 to Cast(6, "BOX", OnlineSquare(6,5)),
        5 to Cast(3, "sunwukong.shapeshift", borrowed = true),
        6 to Cast(6, "ILLUSION", OnlineSquare(7,6), OnlineSquare(3,6)),
        7 to Cast(4, "strix.rewind", OnlineSquare(3,3)),
        8 to Cast(7, "sunwukong.clone", OnlineSquare(6,5)),
        9 to Cast(5, "shiva.rebirth"),
        11 to Cast(5, "shiva.lotus", OnlineSquare(3,6)),
        13 to Cast(4, "strix.timeSkip"))
    val moves = mapOf(1 to ThreeHeroesDemo.Move(1, OnlineSquare(1,0)), 2 to ThreeHeroesDemo.Move(2, OnlineSquare(7,6)),
        3 to ThreeHeroesDemo.Move(4, OnlineSquare(3,3)), 4 to ThreeHeroesDemo.Move(2, OnlineSquare(6,7)),
        5 to ThreeHeroesDemo.Move(1, OnlineSquare(0,0)), 7 to ThreeHeroesDemo.Move(5, OnlineSquare(3,6)),
        8 to ThreeHeroesDemo.Move(2, OnlineSquare(7,6)), 9 to ThreeHeroesDemo.Move(1, OnlineSquare(1,0)),
        10 to ThreeHeroesDemo.Move(2, OnlineSquare(7,5)), 11 to ThreeHeroesDemo.Move(5, OnlineSquare(3,7)),
        12 to ThreeHeroesDemo.Move(2, OnlineSquare(7,6)), 13 to ThreeHeroesDemo.Move(5, OnlineSquare(3,6)))
    fun checkProjection(state: ClientGameState) {
        state.pieces.filter { it.side != state.viewerSide }.forEach { piece ->
            check(piece.abilities.all { !it.available && it.code == "WRONG_FIGURE_COLOR" && !it.borrowed })
            check(!piece.isIllusion)
        }
        check(state.final.borrowedSlots.all { slot -> state.pieces.none { it.id == slot.pieceId && it.side != state.viewerSide } })
        check(state.final.illusions.all { slot -> state.pieces.none { it.id == slot.pieceId && it.side != state.viewerSide } })
        check(state.events.none { event -> event.effectAttributes.keys.any { it.contains("random", true) || it.contains("seed", true) } })
        if (state.turnNumber == 7 && !state.moveUsed && state.viewerSide == OnlineSide.WHITE) {
            val group = state.pieces.filter { it.position in setOf(OnlineSquare(7,6), OnlineSquare(3,6)) }
            check(group.size == 2 && group.all { it.heroId == "CLOWNGANGER" && it.id in 1_000_000_000..1_900_000_000 })
        }
    }
    // Развеивание проигрывается по shiva.dispelled, а соперник видит публичный эффект раздвоения.
    fun expectedVisualIds(state: ClientGameState) = state.events.filter {
        (it.from != null || it.to != null) && (
            (it.abilityId in OnlineFinalEvents.abilities && it.abilityId != "shiva.lotus") ||
                it.effectType in OnlineFinalEvents.effects || it.effectType == OnlineClownSplit.EFFECT
        )
    }.map { it.id }.toSet()

    fun checkFinal(state: ClientGameState) {
        check(state.turnNumber == 15 && state.version == 36L) { "Unexpected final turn/version: ${state.turnNumber}/${state.version}" }
        check(state.pieces.size == 8 && state.economy.whiteHalves == 11 && state.economy.blackHalves == 5)
        val revived = state.final.births.single()
        check(revived.corpseId != null && revived.casterId == 5)
        check(state.events.single { it.effectType == "shiva.revived" }.actorId == revived.casterId)
        check(state.events.single { it.effectType == "shiva.dispelled" }.actorId == 5)
        check(state.events.none { it.effectType == "shiva.planted" })
        check(state.pieces.single { it.id == revived.pieceId }.side == OnlineSide.WHITE)
        check(state.final.lotuses.isEmpty() && state.pieces.none { it.body == "WARD" })
        check(state.final.temporaryForms.isEmpty() && state.final.pendingSkip == null)
        val casts = state.events.filter { it.canonicalKind == "ABILITY_USED" }
        check(casts.all { it.abilityId in OnlineFinalEvents.abilities })
    }
}
