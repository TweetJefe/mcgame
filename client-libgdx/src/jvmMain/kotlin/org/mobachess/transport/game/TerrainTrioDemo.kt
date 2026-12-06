package org.mobachess.transport.game

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSide
import org.mobachess.match.state.OnlineSquare

/** Согласованный серверный terrain_trio_demo, ввод проходит серверные Targets. */
object TerrainTrioDemo {
    val casts = mapOf(1 to ThreeHeroesDemo.Cast(3, "CLOUD", OnlineSquare(3, 5)),
        2 to ThreeHeroesDemo.Cast(5, "PLANT_MINE", null),
        3 to ThreeHeroesDemo.Cast(3, "INVISIBILITY", null),
        4 to ThreeHeroesDemo.Cast(5, "DETONATE", OnlineSquare(5, 6)),
        5 to ThreeHeroesDemo.Cast(4, "MUD", OnlineSquare(3, 0)),
        7 to ThreeHeroesDemo.Cast(4, "AMBUSH", null))
    val moves = mapOf(1 to ThreeHeroesDemo.Move(1, OnlineSquare(1, 7)),
        2 to ThreeHeroesDemo.Move(5, OnlineSquare(5, 5)),
        3 to ThreeHeroesDemo.Move(3, OnlineSquare(4, 1)),
        4 to ThreeHeroesDemo.Move(2, OnlineSquare(7, 6)),
        5 to ThreeHeroesDemo.Move(7, OnlineSquare(6, 5)),
        6 to ThreeHeroesDemo.Move(8, OnlineSquare(3, 0)),
        7 to ThreeHeroesDemo.Move(3, OnlineSquare(6, 2)),
        8 to ThreeHeroesDemo.Move(9, OnlineSquare(3, 1)))
    fun checkProjection(state: ClientGameState) {
        if (state.viewerSide == OnlineSide.WHITE) check(state.terrain.mines.isEmpty())
        val invisible = state.turnNumber in 4..7 || (state.turnNumber == 3 && state.version >= 8)
        if (invisible) {
            if (state.viewerSide == OnlineSide.BLACK) check(state.pieces.none { it.id == 3 })
            else check(state.pieces.single { it.id == 3 }.invisible)
        }
    }
    fun checkCast(state: ClientGameState, ability: String) {
        when (ability) {
            "CLOUD" -> check(state.terrain.clouds.single().cells.size == 9)
            "PLANT_MINE" -> check(state.terrain.mines.single().square == OnlineSquare(6, 5))
            "INVISIBILITY" -> check(state.pieces.single { it.id == 3 }.invisible)
            "DETONATE" -> check(state.pieces.none { it.id in setOf(5, 6) } && state.terrain.blasts.single().cells == listOf(OnlineSquare(5, 6)))
            "MUD" -> check(state.terrain.mud.any { it.square == OnlineSquare(3, 0) && it.kind == "MUD" })
            "AMBUSH" -> check(state.pieces.none { it.id == 4 } && state.terrain.mud.count { it.kind == "AMBUSH" } == 2)
        }
    }
    fun checkFinal(state: ClientGameState) {
        check(state.turnNumber == 9 && state.version == 23L)
        check(state.pieces.map { it.id }.toSet() == setOf(1, 2, 3, 4))
        check(state.pieces.single { it.id == 4 }.position == OnlineSquare(3, 1))
        check(state.economy.whiteHalves == 20 && state.economy.blackHalves == 16)
        check(state.terrain.clouds.isEmpty() && state.terrain.mud.isEmpty() && state.terrain.mines.isEmpty())
        check(state.pieces.none { it.invisible })
    }
}
