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
import model.figures.Empty
import model.figures.King
import model.figures.Knight
import model.figures.Pawn

/** Два завершённых хода владельца цели; возвращение a3 → b1, вдали от клетки Strix. */
object StrixRewindFixture {
    fun square(row: Int, column: Int, side: FigureColor) =
        if (side == FigureColor.WHITE) Position(row, column) else Position(7 - row, 7 - column)

    fun ready(side: FigureColor = FigureColor.WHITE, targetHero: HeroType = HeroType.NONE): Game {
        val field = Field(8)
        val board = mutableMapOf<Position, Figure>()
        for (row in 0..7) for (column in 0..7) {
            val cell = Position(row, column)
            board[cell] = field.createFigure(Empty::class.java, cell, FigureColor.NONE)
        }
        fun put(body: Class<out Figure>, owner: FigureColor, row: Int, column: Int) {
            val cell = square(row, column, side)
            val color = if (side == FigureColor.WHITE) owner
                else if (owner == FigureColor.WHITE) FigureColor.BLACK else FigureColor.WHITE
            board[cell] = field.createFigure(body, cell, color)
        }
        put(King::class.java, FigureColor.WHITE, 0, 0)
        put(King::class.java, FigureColor.BLACK, 7, 7)
        put(Knight::class.java, FigureColor.WHITE, 0, 1)
        put(Knight::class.java, FigureColor.BLACK, 7, 6)
        put(Pawn::class.java, FigureColor.WHITE, 1, 2)
        put(Pawn::class.java, FigureColor.WHITE, 1, 5)
        val heroes = mutableMapOf(square(1, 2, side) to HeroType.STRIX)
        if (targetHero != HeroType.NONE) heroes[square(0, 1, side)] = targetHero
        val game = Game.fromMobaPosition(GamePosition(board, side, CastlingRights.none(), null, 0),
            heroes, HeroRules.defaults()) { 0L }
        fun play(fromRow: Int, fromColumn: Int, toRow: Int, toColumn: Int) {
            check(game.moveFigure(game.currentPlayer, square(fromRow, fromColumn, side), square(toRow, toColumn, side)).isSuccess)
            check(game.endTurn(game.currentPlayer).isSuccess)
        }
        play(0, 1, 2, 0)
        play(7, 6, 5, 5)
        play(1, 5, 2, 5)
        play(5, 5, 7, 6)
        return game
    }
}
