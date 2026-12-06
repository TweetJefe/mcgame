package org.mobachess

import game.core.Game
import game.heroes.HeroType
import model.FigureColor
import model.Position
import model.figures.Pawn
import model.figures.Rook

object CrowAnimationFixture {
    val source = Position(1, 2)
    val target = Position(3, 5)
    val ally = Position(1, 4)

    fun ready(side: FigureColor = FigureColor.WHITE): Game {
        val game = Game.sandbox()
        val enemy = if (side == FigureColor.WHITE) FigureColor.BLACK else FigureColor.WHITE
        check(game.placeEditorPiece(Pawn::class.java, HeroType.BOUNTY_CROW, side, source).isSuccess)
        check(game.placeEditorPiece(Pawn::class.java, HeroType.NONE, side, ally).isSuccess)
        check(game.placeEditorPiece(Rook::class.java, HeroType.NONE, enemy, target).isSuccess)
        check(game.placeEditorPiece(Pawn::class.java, HeroType.NONE, side, Position(3, 3)).isSuccess)
        check(game.placeEditorPiece(Rook::class.java, HeroType.NONE, enemy, Position(4, 3)).isSuccess)
        if (game.currentPlayer.color() == side) check(game.endTurn(game.currentPlayer).isSuccess)
        check(game.moveFigure(game.currentPlayer, Position(4, 3), Position(3, 3)).isSuccess)
        check(game.endTurn(game.currentPlayer).isSuccess)
        return game
    }
}
