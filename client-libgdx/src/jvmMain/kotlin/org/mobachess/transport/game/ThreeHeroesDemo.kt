package org.mobachess.transport.game

import org.mobachess.match.state.OnlineSquare

/** Только фиксированный интеграционный сценарий; допустимость каждого ввода подтверждает сервер. */

object ThreeHeroesDemo {

    data class Cast(val piece: Int, val ability: String, val target: OnlineSquare?)

    data class Move(val piece: Int, val target: OnlineSquare)

    val casts = mapOf(1 to Cast(3, "LASER", OnlineSquare(2, 5)), 2 to Cast(5, "SPEAR", OnlineSquare(1, 1)),

        3 to Cast(3, "TELEPORT", OnlineSquare(4, 2)), 4 to Cast(4, "BOUNTY", OnlineSquare(2, 6)),

        6 to Cast(4, "STEAL", null))

    val moves = mapOf(1 to Move(6, OnlineSquare(2, 6)), 2 to Move(5, OnlineSquare(6, 6)),

        3 to Move(3, OnlineSquare(5, 1)), 4 to Move(4, OnlineSquare(5, 4)),

        5 to Move(1, OnlineSquare(2, 0)), 6 to Move(4, OnlineSquare(4, 4)),

        7 to Move(6, OnlineSquare(6, 6)), 8 to Move(2, OnlineSquare(7, 7)))

}

