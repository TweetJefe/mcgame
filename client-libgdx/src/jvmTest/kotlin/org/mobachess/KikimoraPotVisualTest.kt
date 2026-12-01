package org.mobachess

import game.core.Game
import game.heroes.HeroType
import game.heroes.kikimora.KikimoraAbility
import model.FigureColor
import model.Position
import model.figures.Bishop
import model.figures.Rook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.KikimoraPotEffectFactory
import org.mobachess.presentation.animation.SpriteEffectTimeline

class KikimoraPotVisualTest {
    @Test fun theVictimRemainsVisibleUntilFrameNineThenThePotRemainsAfterTheEffect() {
        for (side in listOf(FigureColor.WHITE, FigureColor.BLACK)) {
            val game = Game.sandbox()
            val source = Position(3, 3)
            val target = Position(3, 4)
            assertTrue(game.placeEditorPiece(Bishop::class.java, HeroType.KIKIMORA, side, source).isSuccess)
            val enemy = if (side == FigureColor.WHITE) FigureColor.BLACK else FigureColor.WHITE
            assertTrue(game.placeEditorPiece(Rook::class.java, HeroType.NONE, enemy, target).isSuccess)
            if (side == FigureColor.BLACK) assertTrue(game.endTurn(game.currentPlayer).isSuccess)
            val before = game.snapshot
            val timeline = SpriteEffectTimeline(KikimoraPotEffectFactory())
            timeline.update(game, before, 0f)
            assertFalse(game.useAbility(game.currentPlayer, source, Position(7, 7), KikimoraAbility.CLAY_POT).isSuccess)
            timeline.update(game, game.snapshot, 0f)
            assertTrue(timeline.active.isEmpty())
            assertTrue(game.useAbility(game.currentPlayer, source, target, KikimoraAbility.CLAY_POT).isSuccess)
            val after = game.snapshot
            val actual = after.pieceAt(target)
            assertTrue(actual.isPotted)
            timeline.update(game, after, 0f)
            timeline.update(game, after, 0f)
            assertEquals(target, timeline.active.single().effect.square)
            assertEquals(before.pieceAt(target), timeline.modelFor(actual, 16))
            val switch = (KikimoraPotEffectFactory.REVEAL_FRAME - 1) / 16f * KikimoraPotEffectFactory.DURATION
            timeline.update(game, after, switch - .001f)
            assertFalse(timeline.modelFor(actual, 16).isPotted)
            timeline.update(game, after, .002f)
            assertTrue(timeline.modelFor(actual, 16).isPotted)
            assertEquals(after, game.snapshot)
            timeline.update(game, after, 2f)
            assertTrue(timeline.active.isEmpty())
            assertTrue(timeline.modelFor(actual, 16).isPotted)
            val loaded = SpriteEffectTimeline(KikimoraPotEffectFactory())
            loaded.update(Any(), after, 0f)
            assertTrue(loaded.active.isEmpty())
            assertTrue(loaded.modelFor(actual, 16).isPotted)
        }
    }
}
