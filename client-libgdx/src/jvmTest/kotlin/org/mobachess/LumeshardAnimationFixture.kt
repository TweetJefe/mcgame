package org.mobachess

import game.core.Game
import game.heroes.HeroType
import model.FigureColor
import model.Position
import model.figures.Bishop
import model.figures.Rook

object LumeshardAnimationFixture {
    val source = Position(1, 2)
    val target = Position(3, 4)
    val destination = Position(6, 5)
    val ginseng = Position(5, 6)
    val whiteTarget = Position(5, 4)
    val copiedDestination = Position(0, 3)

    fun game(side: FigureColor = FigureColor.WHITE, copier: Boolean = false): Game = Game.sandbox().also { game ->
        val enemy = if (side == FigureColor.WHITE) FigureColor.BLACK else FigureColor.WHITE
        check(game.placeEditorPiece(Bishop::class.java, HeroType.LUMESHARD, side, source).isSuccess)
        check(game.placeEditorPiece(Rook::class.java, HeroType.NONE, enemy, target).isSuccess)
        if (copier) {
            check(game.placeEditorPiece(Bishop::class.java, HeroType.GINSENG, FigureColor.BLACK, ginseng).isSuccess)
            check(game.placeEditorPiece(Rook::class.java, HeroType.NONE, FigureColor.WHITE, whiteTarget).isSuccess)
        }
        if (side == FigureColor.BLACK) check(game.endTurn(game.currentPlayer).isSuccess)
    }
}
