package org.mobachess

import game.core.Game
import game.heroes.AbilityRequest
import game.heroes.HeroType
import game.heroes.chronomlin.ChronomlinAbility
import game.heroes.ginseng.GinsengAbility
import game.history.GameEvent
import model.FigureColor
import model.Position
import model.figures.Bishop
import model.figures.Pawn
import model.figures.Rook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.ChronomlinGrapplePlan
import org.mobachess.presentation.animation.ChronomlinGrappleTimeline
import org.mobachess.render.BoardGeometry

class ChronomlinGrappleVisualTest {
    @Test fun harpoonArrivesBeforeTheCasterStartsMovingInEitherOrientation() {
        val game = Game.sandbox()
        val from = Position(1, 1)
        val target = Position(6, 6)
        val landing = Position(5, 5)
        assertTrue(game.placeEditorPiece(Pawn::class.java, HeroType.CHRONOMLIN, FigureColor.WHITE, from).isSuccess)
        assertTrue(game.placeEditorPiece(Rook::class.java, HeroType.NONE, FigureColor.BLACK, target).isSuccess)
        val timeline = ChronomlinGrappleTimeline()
        timeline.update(game, game.snapshot, 0f)
        assertTrue(game.useAbility(game.currentPlayer, from, target, ChronomlinAbility.GRAPPLE).isSuccess)
        val confirmed = game.snapshot
        timeline.update(game, confirmed, 0f)
        timeline.update(game, confirmed, 0f)
        val plan = timeline.active.single().plan
        assertEquals(target, plan.target)
        assertEquals(landing, plan.landing)
        for (flipped in listOf(false, true)) {
            val geometry = BoardGeometry().apply { this.flipped = flipped }
            assertTrue(plan.flightProgress(ChronomlinGrapplePlan.FLIGHT_SECONDS / 2) in 0f..1f)
            assertEquals(geometry.anchor(from), plan.casterPose(ChronomlinGrapplePlan.FLIGHT_SECONDS, geometry).anchor)
            assertEquals(1f, plan.flightProgress(ChronomlinGrapplePlan.FLIGHT_SECONDS), 0f)
            val middle = plan.casterPose(ChronomlinGrapplePlan.FLIGHT_SECONDS + ChronomlinGrapplePlan.PULL_SECONDS / 2, geometry)
            assertTrue(middle.anchor != geometry.anchor(from) && middle.anchor != geometry.anchor(landing))
            assertEquals(geometry.anchor(landing), plan.casterPose(ChronomlinGrapplePlan.DURATION, geometry).anchor)
        }
        assertEquals(confirmed, game.snapshot)
        timeline.update(game, confirmed, ChronomlinGrapplePlan.DURATION)
        assertTrue(timeline.active.isEmpty())
        timeline.update(Any(), confirmed, 0f)
        assertTrue(timeline.active.isEmpty())
        timeline.update(game, confirmed, 0f)
        assertTrue(timeline.active.isEmpty())
    }

    @Test fun copiedGrappleUsesGinsengAsTheChainSourceAndResetCancelsIt() {
        val game = Game.sandbox()
        val source = Position(1, 1)
        val target = Position(1, 5)
        val copier = Position(5, 5)
        assertTrue(game.placeEditorPiece(Pawn::class.java, HeroType.CHRONOMLIN, FigureColor.WHITE, source).isSuccess)
        assertTrue(game.placeEditorPiece(Rook::class.java, HeroType.NONE, FigureColor.WHITE, target).isSuccess)
        assertTrue(game.placeEditorPiece(Bishop::class.java, HeroType.GINSENG, FigureColor.BLACK, copier).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, source, target, ChronomlinAbility.GRAPPLE).isSuccess)
        val originalLanding = Position(1, 4)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, copier, originalLanding, GinsengAbility.COPY_SPELL).isSuccess)
        repeat(2) { assertTrue(game.endTurn(game.currentPlayer).isSuccess) }
        val before = game.snapshot
        val timeline = ChronomlinGrappleTimeline()
        timeline.update(game, before, 0f)
        assertTrue(game.useAbility(game.currentPlayer, AbilityRequest(copier,
            ChronomlinAbility.GRAPPLE, target, null, true)).isSuccess)
        val after = game.snapshot
        assertTrue(after.events().last { it.kind() == GameEvent.Kind.ABILITY_USED }.borrowed())
        timeline.update(game, after, 0f)
        assertEquals(copier, timeline.active.single().plan.origin)
        assertEquals(target, timeline.active.single().plan.target)
        assertEquals(HeroType.GINSENG, game.getPieceState(timeline.active.single().plan.pieceId).hero())
        timeline.update(Any(), after, 0f)
        assertTrue(timeline.active.isEmpty())
        val loaded = ChronomlinGrappleTimeline()
        loaded.update(game, after, 0f)
        assertTrue(loaded.active.isEmpty())
    }
}
