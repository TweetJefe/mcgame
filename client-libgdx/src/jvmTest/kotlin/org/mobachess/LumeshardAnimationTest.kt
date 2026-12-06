package org.mobachess

import game.heroes.AbilityRequest
import game.heroes.HeroType
import game.heroes.ginseng.GinsengAbility
import game.heroes.lumeshard.LumeshardAbility
import game.heroes.moleminer.MoleminerAbility
import model.FigureColor
import model.Position
import model.figures.Pawn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.DirectedBeamTimeline
import org.mobachess.presentation.animation.LumeshardAnimationArt
import org.mobachess.presentation.animation.LumeshardLaserFactory
import org.mobachess.presentation.animation.LumeshardPortalFactory
import org.mobachess.presentation.animation.LumeshardTeleportAnimationFactory
import org.mobachess.presentation.animation.PieceAnimationTimeline
import org.mobachess.presentation.animation.SpriteEffectTimeline
import org.mobachess.render.BoardGeometry

class LumeshardAnimationTest {
    @Test fun laserUsesConfirmedSourceAndTargetAndDoesNotReplayHistoryOrRejectedActions() {
        val game = LumeshardAnimationFixture.game()
        val timeline = DirectedBeamTimeline(LumeshardLaserFactory())
        timeline.update(game, game.snapshot, 0f)
        assertFalse(game.useAbility(game.currentPlayer, LumeshardAnimationFixture.source,
            LumeshardAnimationFixture.source, LumeshardAbility.LASER).isSuccess)
        timeline.update(game, game.snapshot, 0f)
        assertTrue(timeline.active.isEmpty())
        assertTrue(game.useAbility(game.currentPlayer, LumeshardAnimationFixture.source,
            LumeshardAnimationFixture.target, LumeshardAbility.LASER).isSuccess)
        val confirmed = game.snapshot
        timeline.update(game, confirmed, 0f)
        timeline.update(game, confirmed, 0f)
        val beam = timeline.active.single().beam
        assertEquals(LumeshardAnimationFixture.source, beam.from)
        assertEquals(LumeshardAnimationFixture.target, beam.to)
        assertTrue(game.getPieceState(beam.to).isBlinded)
        assertEquals(confirmed, game.snapshot)
        val loaded = DirectedBeamTimeline(LumeshardLaserFactory())
        loaded.update(Any(), confirmed, 0f)
        assertTrue(loaded.active.isEmpty())
        timeline.update(game, confirmed, beam.duration)
        assertTrue(timeline.active.isEmpty())
    }

    @Test fun portalOpensAtDestinationHalfwayAndModelSinksEmergesAndLandsInBothBoardOrientations() {
        for (side in listOf(FigureColor.WHITE, FigureColor.BLACK)) {
            val game = LumeshardAnimationFixture.game(side)
            val before = game.snapshot
            val portals = SpriteEffectTimeline(LumeshardPortalFactory())
            portals.update(game, before, 0f)
            assertTrue(game.useAbility(game.currentPlayer, LumeshardAnimationFixture.source,
                LumeshardAnimationFixture.destination, LumeshardAbility.TELEPORT).isSuccess)
            val after = game.snapshot
            val cast = after.events().last { it.isAbility(LumeshardAbility.TELEPORT) }
            val animation = LumeshardTeleportAnimationFactory().create(cast, before, after)!!
            portals.update(game, after, 0f)
            assertEquals(2, portals.active.size)
            assertEquals(listOf(LumeshardAnimationFixture.source), portals.active.filter { it.visible }.map { it.effect.square })
            for (flipped in listOf(false, true)) {
                val geometry = BoardGeometry().also { it.flipped = flipped }
                val origin = geometry.anchor(LumeshardAnimationFixture.source)
                val destination = geometry.anchor(LumeshardAnimationFixture.destination)
                val start = animation.pose(0f, geometry)
                val sinking = animation.pose(.65f, geometry)
                val hidden = animation.pose(1.1f, geometry)
                val emerging = animation.pose(1.7f, geometry)
                val airborne = animation.pose(1.95f, geometry)
                val landed = animation.pose(2.3f, geometry)
                assertEquals(origin, start.anchor)
                assertTrue(sinking.anchor.y < origin.y && sinking.sizeScale < 1f && sinking.clipBelowGround)
                assertEquals(0f, hidden.opacity, .0001f)
                assertEquals(destination, emerging.ground)
                assertTrue(emerging.anchor.y < destination.y && emerging.clipBelowGround)
                assertTrue(airborne.anchor.y > destination.y)
                assertEquals(destination, landed.anchor)
                assertEquals(1f, landed.opacity, .0001f)
                assertEquals(1f, landed.sizeScale, .0001f)
            }
            portals.update(game, after, LumeshardAnimationArt.TELEPORT_SECONDS / 2)
            assertEquals(listOf(LumeshardAnimationFixture.destination), portals.active.filter { it.visible }.map { it.effect.square })
            assertEquals(0f, portals.active.single().localAge, .0001f)
            assertEquals(after, game.snapshot)
            portals.update(game, after, LumeshardAnimationArt.PORTAL_SECONDS)
            assertTrue(portals.active.isEmpty())
        }
    }

    @Test fun invalidTeleportDoesNotAnimateAndANewerMoveOrSessionClearsTheOldModelPose() {
        val game = LumeshardAnimationFixture.game()
        val before = game.snapshot
        val pieces = PieceAnimationTimeline()
        val portals = SpriteEffectTimeline(LumeshardPortalFactory())
        pieces.update(game, before, 0f)
        portals.update(game, before, 0f)
        assertFalse(game.useAbility(game.currentPlayer, LumeshardAnimationFixture.source,
            Position(6, 6), LumeshardAbility.TELEPORT).isSuccess)
        portals.update(game, game.snapshot, 0f)
        assertTrue(portals.active.isEmpty())
        assertTrue(game.useAbility(game.currentPlayer, LumeshardAnimationFixture.source,
            LumeshardAnimationFixture.destination, LumeshardAbility.TELEPORT).isSuccess)
        pieces.update(game, game.snapshot, 0f)
        val id = game.getPieceState(LumeshardAnimationFixture.destination).id()
        assertNotNull(pieces.pose(id, BoardGeometry()))
        assertTrue(game.moveFigure(game.currentPlayer, LumeshardAnimationFixture.destination, Position(5, 4)).isSuccess)
        pieces.update(game, game.snapshot, 0f)
        assertNull(pieces.pose(id, BoardGeometry()))
        val loaded = PieceAnimationTimeline()
        loaded.update(Any(), game.snapshot, 0f)
        assertNull(loaded.pose(id, BoardGeometry()))
        portals.update(Any(), game.snapshot, 0f)
        assertTrue(portals.active.isEmpty())
    }

    @Test fun copiedAbilitiesKeepGinsengIdentityAndUseItsActualOrigin() {
        for (teleport in listOf(false, true)) {
            val game = LumeshardAnimationFixture.game(copier = true)
            val sourceTarget = if (teleport) LumeshardAnimationFixture.destination else LumeshardAnimationFixture.target
            val ability = if (teleport) LumeshardAbility.TELEPORT else LumeshardAbility.LASER
            assertTrue(game.useAbility(game.currentPlayer, LumeshardAnimationFixture.source, sourceTarget, ability).isSuccess)
            assertTrue(game.endTurn(game.currentPlayer).isSuccess)
            assertTrue(game.useAbility(game.currentPlayer, LumeshardAnimationFixture.ginseng,
                if (teleport) LumeshardAnimationFixture.destination else LumeshardAnimationFixture.source, GinsengAbility.COPY_SPELL).isSuccess)
            repeat(2) { assertTrue(game.endTurn(game.currentPlayer).isSuccess) }
            val before = game.snapshot
            val target = if (teleport) LumeshardAnimationFixture.copiedDestination else LumeshardAnimationFixture.whiteTarget
            assertTrue(game.useAbility(game.currentPlayer, AbilityRequest(LumeshardAnimationFixture.ginseng,
                ability, target, null, true)).isSuccess)
            val after = game.snapshot
            val cast = after.events().last { it.isAbility(ability) }
            if (teleport) {
                val animation = LumeshardTeleportAnimationFactory().create(cast, before, after)!!
                assertEquals(BoardGeometry().anchor(LumeshardAnimationFixture.ginseng), animation.pose(0f, BoardGeometry()).anchor)
                assertEquals(HeroType.GINSENG, after.pieceAt(target).hero())
            } else {
                val beam = LumeshardLaserFactory().create(cast, before, after)!!
                assertEquals(LumeshardAnimationFixture.ginseng, beam.from)
                assertEquals(target, beam.to)
            }
        }
    }

    @Test fun teleportIntoAMineDoesNotResurrectTheDeadCasterInTheAnimation() {
        val game = LumeshardAnimationFixture.game()
        val target = LumeshardAnimationFixture.destination
        assertTrue(game.placeEditorPiece(Pawn::class.java, HeroType.MOLEMINER, FigureColor.BLACK, target).isSuccess)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, target, null, MoleminerAbility.PLANT_MINE).isSuccess)
        assertTrue(game.moveFigure(game.currentPlayer, target, Position(5, 5)).isSuccess)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        val before = game.snapshot
        assertTrue(game.useAbility(game.currentPlayer, LumeshardAnimationFixture.source, target, LumeshardAbility.TELEPORT).isSuccess)
        val after = game.snapshot
        val cast = after.events().last { it.isAbility(LumeshardAbility.TELEPORT) }
        assertNull(LumeshardTeleportAnimationFactory().create(cast, before, after))
        assertEquals(2, LumeshardPortalFactory().createAll(cast, before, after).size)
    }
}
