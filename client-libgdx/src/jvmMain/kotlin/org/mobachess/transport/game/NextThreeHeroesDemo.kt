package org.mobachess.transport.game

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSquare

/** Сценарий сервера next_three_heroes_demo; законность ввода проверяет сервер. */
object NextThreeHeroesDemo {
    val casts = mapOf(1 to ThreeHeroesDemo.Cast(3, "CHAIN_LIGHTNING", OnlineSquare(6, 1)),
        2 to ThreeHeroesDemo.Cast(5, "YARN", OnlineSquare(1, 3)),
        3 to ThreeHeroesDemo.Cast(3, "THUNDERSTORM", null),
        4 to ThreeHeroesDemo.Cast(5, "CLAY_POT", OnlineSquare(2, 4)),
        5 to ThreeHeroesDemo.Cast(4, "GRAPPLE", OnlineSquare(4, 1)),
        7 to ThreeHeroesDemo.Cast(4, "EVOLVE", null))
    val moves = mapOf(1 to ThreeHeroesDemo.Move(1, OnlineSquare(1, 0)),
        2 to ThreeHeroesDemo.Move(2, OnlineSquare(6, 7)),
        3 to ThreeHeroesDemo.Move(1, OnlineSquare(2, 0)),
        4 to ThreeHeroesDemo.Move(2, OnlineSquare(7, 7)),
        5 to ThreeHeroesDemo.Move(1, OnlineSquare(1, 0)),
        6 to ThreeHeroesDemo.Move(2, OnlineSquare(6, 7)),
        7 to ThreeHeroesDemo.Move(1, OnlineSquare(0, 0)))
    fun checkCast(state: ClientGameState, ability: String) {
        when (ability) {
            "CHAIN_LIGHTNING" -> check(state.lightning.charges.any { it.casterId == 3 && it.targetId == 7 && it.count == 1 })
            "YARN" -> check(state.pieces.filter { it.id in setOf(8, 9) }.let { it.size == 2 && it.all { piece -> piece.stunned } })
            "THUNDERSTORM" -> check(state.pieces.none { it.id == 7 } && state.lightning.charges.none { it.casterId == 3 })
            "CLAY_POT" -> check(state.pieces.first { it.id == 10 }.potted)
            "GRAPPLE" -> check(state.pieces.first { it.id == 4 }.position == OnlineSquare(3, 1))
            "EVOLVE" -> check(state.pieces.first { it.id == 4 }.body == "BISHOP")
        }
    }
    fun checkFinal(state: ClientGameState) {
        check(state.turnNumber == 8)
        check(state.pieces.none { it.id == 7 })
        check(state.pieces.first { it.id == 10 }.potted)
        check(state.pieces.first { it.id == 4 }.let { it.body == "BISHOP" && it.position == OnlineSquare(3, 1) })
        check(state.events.filter { it.canonicalKind == "ABILITY_USED" }.map { it.abilityId }.toSet() == casts.values.map { it.ability }.toSet())
    }
}
