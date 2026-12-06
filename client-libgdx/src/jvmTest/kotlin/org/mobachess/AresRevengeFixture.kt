package org.mobachess

import game.core.Game
import game.heroes.HeroRules
import game.heroes.HeroType
import game.state.CastlingRights
import game.state.GamePosition
import model.Field
import model.Figure
import model.FigureColor
import model.Position
import model.figures.Bishop
import model.figures.Empty
import model.figures.King
import model.figures.Knight
import model.figures.Pawn
import model.figures.Rook

object AresRevengeFixture {
    val source = Position(1, 2)
    val chargedSquare = Position(2, 3)
    val chargedCaptor = Position(4, 3)
    val unchargedCaptor = Position(4, 2)

    fun ready(charged: Boolean = true): Game {
        val field = Field(8)
        val board = mutableMapOf<Position, Figure>()
        for (row in 0..7) for (column in 0..7) {
            val square = Position(row, column)
            board[square] = field.createFigure(Empty::class.java, square, FigureColor.NONE)
        }
        fun put(body: Class<out Figure>, side: FigureColor, square: Position) {
            board[square] = field.createFigure(body, square, side)
        }
        put(King::class.java, FigureColor.WHITE, Position(0, 0))
        put(King::class.java, FigureColor.BLACK, Position(7, 7))
        put(Knight::class.java, FigureColor.WHITE, Position(0, 1))
        put(Bishop::class.java, FigureColor.WHITE, source)
        put(Rook::class.java, FigureColor.BLACK, if (charged) chargedCaptor else unchargedCaptor)
        if (charged) put(Pawn::class.java, FigureColor.BLACK, chargedSquare)
        val game = Game.fromMobaPosition(GamePosition(board, FigureColor.WHITE, CastlingRights.none(), null, 0),
            mapOf(source to HeroType.ARES), HeroRules.defaults()) { 0L }
        val from = if (charged) source else Position(0, 1)
        val to = if (charged) chargedSquare else Position(2, 0)
        check(game.moveFigure(game.currentPlayer, from, to).isSuccess)
        check(game.endTurn(game.currentPlayer).isSuccess)
        return game
    }

    fun capture(game: Game, charged: Boolean = true) {
        check(game.moveFigure(game.currentPlayer, if (charged) chargedCaptor else unchargedCaptor,
            if (charged) chargedSquare else source).isSuccess)
    }
}
