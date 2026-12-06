package org.mobachess

import game.core.Game
import game.heroes.HeroType
import game.heroes.clownganger.ClowngangerAbility
import model.FigureColor
import model.Position
import model.figures.Knight
import model.figures.Rook
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.presentation.animation.ClownBoxEffectFactory
import org.mobachess.presentation.animation.SpriteEffectTimeline

class ClownBoxVisualTest {
    @Test fun originalChangesOnlyUnderTheCloudAndBoxSurvivesAnimationAndReload() {
        for (side in listOf(FigureColor.WHITE, FigureColor.BLACK)) {
            val game = Game.sandbox()
            val source = Position(3, 3)
            val target = Position(3, 4)
            assertTrue(game.placeEditorPiece(Knight::class.java, HeroType.CLOWNGANGER, side, source).isSuccess)
            assertTrue(game.placeEditorPiece(Rook::class.java, HeroType.NONE, side, target).isSuccess)
            if (side == FigureColor.BLACK) assertTrue(game.endTurn(game.currentPlayer).isSuccess)
            val before = game.snapshot
            val timeline = SpriteEffectTimeline(ClownBoxEffectFactory())
            timeline.update(game, before, 0f)
            assertFalse(game.useAbility(game.currentPlayer, source, Position(7, 7), ClowngangerAbility.BOX).isSuccess)
            timeline.update(game, game.snapshot, 0f)
            assertTrue(timeline.active.isEmpty())
            assertTrue(game.useAbility(game.currentPlayer, source, target, ClowngangerAbility.BOX).isSuccess)
            val after = game.snapshot
            val actual = after.pieceAt(target)
            assertTrue(actual.isBoxed)
            timeline.update(game, after, 0f)
            timeline.update(game, after, 0f)
            assertEquals(1, timeline.active.size)
            assertEquals(target, timeline.active.single().effect.square)
            assertEquals(before.pieceAt(target), timeline.modelFor(actual, 16))
            val switch = (ClownBoxEffectFactory.REVEAL_FRAME - 1) / 16f * ClownBoxEffectFactory.DURATION
            timeline.update(game, after, switch - .001f)
            assertFalse(timeline.modelFor(actual, 16).isBoxed)
            timeline.update(game, after, .002f)
            assertTrue(timeline.modelFor(actual, 16).isBoxed)
            timeline.update(game, after, 2f)
            assertTrue(timeline.active.isEmpty())
            assertTrue(timeline.modelFor(actual, 16).isBoxed)
            assertEquals(after, game.snapshot)
            val loaded = SpriteEffectTimeline(ClownBoxEffectFactory())
            loaded.update(Any(), after, 0f)
            assertTrue(loaded.active.isEmpty())
            assertTrue(loaded.modelFor(actual, 16).isBoxed)
        }
    }
}
