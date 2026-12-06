package org.mobachess.transport.game

import org.mobachess.match.state.*
import org.mobachess.presentation.animation.OnlineLifeEvents

/** Согласованный серверный life_trio_demo. Случайные результаты читаются из событий. */
object LifeTrioDemo {
    val casts = mapOf(1 to ThreeHeroesDemo.Cast(4, "SUMMON_YAGA", null),
        2 to ThreeHeroesDemo.Cast(5, "leshy.vine", null), 3 to ThreeHeroesDemo.Cast(3, "phoenix.rebirth", null),
        4 to ThreeHeroesDemo.Cast(5, "leshy.forest", null),
        9 to ThreeHeroesDemo.Cast(3, "supernova.pull", OnlineSquare(5, 4)),
        11 to ThreeHeroesDemo.Cast(3, "supernova.shuffle", OnlineSquare(4, 3)))
    val moves = mapOf(1 to ThreeHeroesDemo.Move(3, OnlineSquare(4, 3)),
        2 to ThreeHeroesDemo.Move(2, OnlineSquare(7, 6)),
        3 to ThreeHeroesDemo.Move(1, OnlineSquare(1, 0)),
        4 to ThreeHeroesDemo.Move(2, OnlineSquare(7, 7)),
        5 to ThreeHeroesDemo.Move(4, OnlineSquare(4, 0)),
        6 to ThreeHeroesDemo.Move(2, OnlineSquare(7, 6)),
        7 to ThreeHeroesDemo.Move(1, OnlineSquare(0, 0)),
        8 to ThreeHeroesDemo.Move(2, OnlineSquare(7, 7)),
        9 to ThreeHeroesDemo.Move(3, OnlineSquare(4, 4)),
        10 to ThreeHeroesDemo.Move(2, OnlineSquare(7, 6)),
        11 to ThreeHeroesDemo.Move(1, OnlineSquare(1, 0)))
    fun checkProjection(state: ClientGameState) {
        state.pieces.filter { it.side != state.viewerSide }.forEach { check(!it.resourcesVisible && it.abilities.none { ability -> ability.available }) }
        state.pieces.filter { !it.resourcesVisible }.forEach { check(it.cooldown == 0 && it.ultimateCharge == 0) }
        check(state.events.none { "random" in it.effectAttributes || "seed" in it.effectAttributes })
    }
    fun checkCast(state: ClientGameState, ability: String) {
        when (ability.substringAfter('.').uppercase()) {
            "SUMMON_YAGA" -> check(state.pieces.single { it.id == 10 }.let { it.heroId == "BABA_YAGA" && it.body == "PAWN" && it.position == OnlineSquare(1, 3) })
            "VINE" -> check(state.life.vines.single().cells == listOf(OnlineSquare(4, 5), OnlineSquare(3, 5), OnlineSquare(2, 5)))
            "REBIRTH" -> check(state.pieces.single { it.id == 3 }.body == "EGG" && state.life.eggs.single().pieceId == 3)
            "FOREST" -> check(state.pieces.filter { it.tree }.map { it.id }.toSet() == setOf(6, 7))
            "PULL", "SHUFFLE" -> {
                val event = state.events.last { it.effectType == "supernova.${ability.substringAfter('.').lowercase()}" }
                val placements = OnlineLifeEvents.placements(event)
                check(placements.isNotEmpty())
                placements.forEach { check(state.pieces.single { piece -> piece.id == it.id }.position == it.to) }
            }
        }
    }
    fun checkFinal(state: ClientGameState) {
        check(state.turnNumber == 12 && state.version == 29L)
        check(state.pieces.map { it.id }.toSet() == setOf(1, 2, 3, 4, 5, 6, 7, 10))
        check(state.pieces.single { it.id == 3 }.let { it.heroId == "SUPERNOVA" && it.body == "ARCHBISHOP" })
        check(state.pieces.single { it.id == 10 }.let { it.heroId == "IZBA" && it.body == "ROOK" })
        check(state.life.vines.isEmpty() && state.life.eggs.isEmpty())
        check(state.life.trees.single().targetId == 7 && state.pieces.single { it.id == 7 }.tree)
    }
}