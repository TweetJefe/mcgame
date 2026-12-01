package org.mobachess

import game.core.Game
import game.summoning.SummonState
import game.heroes.shiva.ShivaMechanic
import game.creation.CreationMechanic
import game.heroes.HeroType
import game.heroes.shiva.ShivaAbility
import model.FigureColor
import model.Position
import model.figures.Pawn
import model.figures.Rook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.ShivaRebirthEffectFactory
import org.mobachess.presentation.animation.SpriteEffectTimeline

object ShivaRebirthFixture {
    fun ready(two: Boolean = true): Game = Game.sandbox().also { game ->
        check(game.placeEditorPiece(Rook::class.java, HeroType.SHIVA, FigureColor.WHITE, Position(0, 2)).isSuccess)
        check(game.placeEditorPiece(Pawn::class.java, HeroType.BOUNTY_CROW, FigureColor.WHITE, Position(2, 1)).isSuccess)
        check(game.placeEditorPiece(Rook::class.java, HeroType.NONE, FigureColor.BLACK, Position(4, 1)).isSuccess)
        if (two) check(game.placeEditorPiece(Pawn::class.java, HeroType.NONE, FigureColor.BLACK, Position(2, 2)).isSuccess)
        check(game.moveFigure(game.currentPlayer, Position(0, 2), source(two)).isSuccess)
        check(game.endTurn(game.currentPlayer).isSuccess)
        check(game.moveFigure(game.currentPlayer, Position(4, 1), Position(2, 1)).isSuccess)
        check(game.endTurn(game.currentPlayer).isSuccess)
        // Пропускаем законные пустые результаты случайной ориентации до роли «герой белым».
        while (SummonState.initial(game.snapshot.mechanics().get(ShivaMechanic.KEY).random()).choose(2).index() != 0) {
            check(game.useAbility(game.currentPlayer, source(two), null, ShivaAbility.REBIRTH).isSuccess)
        }
    }
    fun source(two: Boolean = true) = Position(if (two) 2 else 1, 2)
}

class ShivaRebirthVisualTest {
    @Test fun everyRevivedLifeGetsOneEffectAtItsBirthCellWithoutReplayingHistory() {
        for (two in listOf(false, true)) {
            val game = ShivaRebirthFixture.ready(two)
            val timeline = SpriteEffectTimeline(ShivaRebirthEffectFactory())
            timeline.update(game, game.snapshot, 0f)
            assertTrue(game.useAbility(game.currentPlayer, ShivaRebirthFixture.source(two), null, ShivaAbility.REBIRTH).isSuccess)
            val after = game.snapshot
            timeline.update(game, after, 0f)
            timeline.update(game, after, 0f)
            val births = after.mechanics().get(CreationMechanic.KEY).births()
            assertEquals(if (two) 2 else 1, timeline.active.size)
            assertEquals(births.keys, timeline.active.map { it.effect.subjectId }.toSet())
            for (playing in timeline.active) {
                assertEquals(births.getValue(playing.effect.subjectId).square(), playing.effect.square)
                assertTrue(playing.effect.blendFrames)
            }
            val ids = timeline.active.map { it.effect.subjectId!! }
            for (id in ids) assertTrue(!ShivaRebirthEffectFactory.isRevealed(id, timeline.active))
            assertTrue(ShivaRebirthEffectFactory.isRevealed(-1L, timeline.active))
            timeline.update(game, after, ShivaRebirthEffectFactory.REVEAL_SECONDS - .001f)
            for (id in ids) assertTrue(!ShivaRebirthEffectFactory.isRevealed(id, timeline.active))
            timeline.update(game, after, .002f)
            for (id in ids) assertTrue(ShivaRebirthEffectFactory.isRevealed(id, timeline.active))
            assertEquals(after, game.snapshot)
            val loaded = SpriteEffectTimeline(ShivaRebirthEffectFactory())
            loaded.update(Any(), after, 0f)
            assertTrue(loaded.active.isEmpty())
            timeline.update(game, after, ShivaRebirthEffectFactory.DURATION)
            assertTrue(timeline.active.isEmpty())
        }
    }
}
