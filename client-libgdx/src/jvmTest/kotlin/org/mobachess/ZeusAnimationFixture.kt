package org.mobachess

import game.core.Game
import game.heroes.HeroType
import game.heroes.zeus.ZeusAbility
import model.FigureColor
import model.Position
import model.figures.Bishop
import model.figures.Rook

object ZeusAnimationFixture {
    val source = Position(1, 1)
    val targets = listOf(Position(1, 3), Position(2, 4), Position(3, 6))
    val ginseng = Position(5, 7)
    val whiteTarget = Position(5, 5)

    fun game(targetCount: Int = 3, copier: Boolean = false): Game = Game.sandbox().also { game ->
        check(game.placeEditorPiece(Rook::class.java, HeroType.ZEUS, FigureColor.WHITE, source).isSuccess)
        targets.take(targetCount).forEach {
            check(game.placeEditorPiece(Rook::class.java, HeroType.NONE, FigureColor.BLACK, it).isSuccess)
        }
        if (copier) {
            check(game.placeEditorPiece(Bishop::class.java, HeroType.GINSENG, FigureColor.BLACK, ginseng).isSuccess)
            check(game.placeEditorPiece(Rook::class.java, HeroType.NONE, FigureColor.WHITE, whiteTarget).isSuccess)
        }
    }

    fun chain(game: Game) {
        check(game.useAbility(game.currentPlayer, source, targets.first(), ZeusAbility.CHAIN_LIGHTNING).isSuccess)
    }
}
