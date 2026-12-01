package org.mobachess

import game.core.Game
import game.heroes.HeroType
import game.heroes.moleminer.MoleminerAbility
import model.FigureColor
import model.Position
import model.figures.Pawn
import model.figures.Rook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.MoleminerUltimateArt
import org.mobachess.presentation.animation.MoleminerUltimateTimeline

class MoleminerUltimateVisualTest {
    @Test fun theModelDisappearsAtTakeoffAndTheTargetAtImpactWithoutChangingTheConfirmedState() {
        for (side in listOf(FigureColor.WHITE, FigureColor.BLACK)) {
            val game = Game.sandbox()
            val source = Position(3, 3)
            val target = Position(5, 5)
            assertTrue(game.placeEditorPiece(Pawn::class.java, HeroType.MOLEMINER, side, source).isSuccess)
            val enemy = if (side == FigureColor.WHITE) FigureColor.BLACK else FigureColor.WHITE
            assertTrue(game.placeEditorPiece(Rook::class.java, HeroType.NONE, enemy, target).isSuccess)
            if (side == FigureColor.BLACK) assertTrue(game.endTurn(game.currentPlayer).isSuccess)
            val actor = game.getPieceState(source).id()
            val victim = game.getPieceState(target).id()
            val timeline = MoleminerUltimateTimeline()
            timeline.update(game, game.snapshot, 0f)
            assertTrue(game.useAbility(game.currentPlayer, source, target, MoleminerAbility.DETONATE).isSuccess)
            val confirmed = game.snapshot
            assertTrue(confirmed.pieces().getValue(actor).isRemoved)
            assertTrue(confirmed.pieces().getValue(victim).isRemoved)
            timeline.update(game, confirmed, 0f)
            timeline.update(game, confirmed, 0f)
            assertEquals(setOf(actor, victim), timeline.retainedPieces().map { it.id() }.toSet())
            timeline.update(game, confirmed, MoleminerUltimateArt.TAKEOFF - .001f)
            assertEquals(2, timeline.retainedPieces().size)
            timeline.update(game, confirmed, .002f)
            assertEquals(listOf(victim), timeline.retainedPieces().map { it.id() })
            assertTrue(timeline.active.single().flightProgress > 0f)
            timeline.update(game, confirmed, MoleminerUltimateArt.FLIGHT)
            assertTrue(timeline.retainedPieces().isEmpty())
            assertEquals(1f, timeline.active.single().flightProgress, 0f)
            assertEquals(confirmed, game.snapshot)
            timeline.update(game, confirmed, MoleminerUltimateArt.EXPLOSION)
            assertTrue(timeline.active.isEmpty())
        }
    }

    @Test fun aJumpOnTheSameSquareStillHidesTheModelAndLoadingDoesNotReplayTheExplosion() {
        val game = Game.sandbox()
        val square = Position(0, 0)
        assertTrue(game.placeEditorPiece(Pawn::class.java, HeroType.MOLEMINER, FigureColor.WHITE, square).isSuccess)
        val before = game.snapshot
        val timeline = MoleminerUltimateTimeline()
        timeline.update(game, before, 0f)
        assertFalse(game.useAbility(game.currentPlayer, square, Position(7, 7), MoleminerAbility.DETONATE).isSuccess)
        timeline.update(game, game.snapshot, 0f)
        assertTrue(timeline.active.isEmpty())
        assertTrue(game.useAbility(game.currentPlayer, square, square, MoleminerAbility.DETONATE).isSuccess)
        val after = game.snapshot
        timeline.update(game, after, 0f)
        assertEquals(1, timeline.retainedPieces().size)
        timeline.update(game, after, MoleminerUltimateArt.TAKEOFF)
        assertTrue(timeline.retainedPieces().isEmpty())
        assertEquals(square, timeline.active.single().origin)
        assertEquals(square, timeline.active.single().target)
        timeline.update(Any(), after, 0f)
        assertTrue(timeline.active.isEmpty())
        val loaded = MoleminerUltimateTimeline()
        loaded.update(game, after, 0f)
        assertTrue(loaded.active.isEmpty())
        loaded.update(game, before, 0f)
        assertTrue(loaded.active.isEmpty())
    }
}
