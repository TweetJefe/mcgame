package org.mobachess

import game.heroes.strix.StrixAbility
import game.heroes.strix.StrixMechanic
import game.history.GameEvent
import game.state.GameSnapshot
import game.state.PieceState
import model.FigureColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.PieceAnimationTimeline
import org.mobachess.presentation.animation.SpriteEffectTimeline
import org.mobachess.presentation.animation.StrixRewindAnimationFactory
import org.mobachess.presentation.animation.StrixRewindVisuals
import org.mobachess.presentation.animation.StrixRewindVortexFactory
import org.mobachess.render.BoardGeometry

class StrixRewindAnimationTest {
    @Test fun bothVorticesStartTogetherAndTheFigureCrossfadesOnFrameTenForBothSidesAndBoardOrientations() {
        for (side in listOf(FigureColor.WHITE, FigureColor.BLACK)) {
            val game = StrixRewindFixture.ready(side)
            val source = StrixRewindFixture.square(1, 2, side)
            val from = StrixRewindFixture.square(2, 0, side)
            val to = StrixRewindFixture.square(0, 1, side)
            val target = game.getPieceState(from)
            val before = game.snapshot
            val vortices = SpriteEffectTimeline(StrixRewindVortexFactory())
            vortices.update(game, before, 0f)
            assertTrue(game.useAbility(game.currentPlayer, source, from, StrixAbility.REWIND).isSuccess)
            val after = game.snapshot
            assertEquals(target.id(), game.getPieceState(to).id())
            val event = after.events().last { it.isEffect(StrixMechanic.REWOUND) }
            val animation = StrixRewindAnimationFactory().create(event, before, after)!!
            vortices.update(game, after, 0f)
            vortices.update(game, after, 0f)
            assertEquals(setOf(from, to), vortices.active.map { it.effect.square }.toSet())
            assertEquals(2, vortices.active.size)
            assertTrue(vortices.active.all { it.age == 0f })
            for (flipped in listOf(false, true)) {
                val geometry = BoardGeometry().also { it.flipped = flipped }
                val start = animation.poses(StrixRewindVisuals.TRANSFER_SECONDS - .001f, geometry)
                assertEquals(geometry.anchor(from), start[0].anchor)
                assertEquals(geometry.anchor(to), start[1].anchor)
                assertEquals(1f, start[0].opacity, .00001f)
                assertEquals(0f, start[1].opacity, .00001f)
                val middle = animation.poses(StrixRewindVisuals.TRANSFER_SECONDS + StrixRewindVisuals.FADE_SECONDS / 2, geometry)
                assertEquals(.5f, middle[0].opacity, .00001f)
                assertEquals(.5f, middle[1].opacity, .00001f)
                assertEquals(start.map { it.anchor }, middle.map { it.anchor })
                val end = animation.poses(StrixRewindVisuals.TRANSFER_SECONDS + StrixRewindVisuals.FADE_SECONDS, geometry)
                assertEquals(0f, end[0].opacity, .00001f)
                assertEquals(1f, end[1].opacity, .00001f)
            }
            vortices.update(game, after, StrixRewindVisuals.TRANSFER_SECONDS)
            assertTrue(vortices.active.all { it.frameIndex(16) == 9 })
            assertEquals(after, game.snapshot)
        }
    }

    @Test fun loadingRejectionAndResetDoNotReplayAndANewerMoveCancelsTheOldFigureImages() {
        val game = StrixRewindFixture.ready()
        val before = game.snapshot
        val source = StrixRewindFixture.square(1, 2, FigureColor.WHITE)
        val from = StrixRewindFixture.square(2, 0, FigureColor.WHITE)
        val to = StrixRewindFixture.square(0, 1, FigureColor.WHITE)
        val pieces = PieceAnimationTimeline()
        val vortices = SpriteEffectTimeline(StrixRewindVortexFactory())
        pieces.update(game, before, 0f)
        vortices.update(game, before, 0f)
        assertFalse(game.useAbility(game.currentPlayer, source, source, StrixAbility.REWIND).isSuccess)
        pieces.update(game, game.snapshot, 0f)
        vortices.update(game, game.snapshot, 0f)
        assertTrue(vortices.active.isEmpty())
        assertTrue(game.useAbility(game.currentPlayer, source, from, StrixAbility.REWIND).isSuccess)
        val confirmed = game.snapshot
        val id = game.getPieceState(to).id()
        pieces.update(game, confirmed, 0f)
        vortices.update(game, confirmed, 0f)
        assertNotNull(pieces.poses(id, BoardGeometry()))
        val loaded = SpriteEffectTimeline(StrixRewindVortexFactory())
        loaded.update(Any(), confirmed, 0f)
        assertTrue(loaded.active.isEmpty())
        assertTrue(game.moveFigure(game.currentPlayer, to, StrixRewindFixture.square(2, 2, FigureColor.WHITE)).isSuccess)
        pieces.update(game, game.snapshot, 0f)
        assertNull(pieces.poses(id, BoardGeometry()))
        vortices.update(game, game.snapshot, StrixRewindVisuals.DURATION)
        assertTrue(vortices.active.isEmpty())
        pieces.update(Any(), before, 0f)
        assertFalse(pieces.isPlaying(id))
    }

    @Test fun aDestroyedTargetDoesNotLeaveAGhostButStillShowsBothVortices() {
        val game = StrixRewindFixture.ready()
        val before = game.snapshot
        val source = StrixRewindFixture.square(1, 2, FigureColor.WHITE)
        val from = StrixRewindFixture.square(2, 0, FigureColor.WHITE)
        val to = StrixRewindFixture.square(0, 1, FigureColor.WHITE)
        val target = game.getPieceState(from)
        assertTrue(game.useAbility(game.currentPlayer, source, from, StrixAbility.REWIND).isSuccess)
        val after = game.snapshot
        val pieces = after.pieces().toMutableMap()
        pieces[target.id()] = pieces.getValue(target.id()).hidden(PieceState.Status.CAPTURED)
        val removed = GameSnapshot(after.version(), after.mode(), after.field(), pieces, after.turn(),
            after.active(), after.castlingRights(), after.enPassantTarget(), after.halfmoveClock(), after.repetitions(),
            after.clock(), after.outcome(), after.moves(), after.events(), after.whitePoints(), after.blackPoints(),
            after.whiteCaptures(), after.blackCaptures(), after.drawOffer(), after.heroRules(), after.draft(), after.mechanics())
        val event = after.events().last { it.isEffect(StrixMechanic.REWOUND) }
        assertNull(StrixRewindAnimationFactory().create(event, before, removed))
        assertEquals(2, StrixRewindVortexFactory().createAll(event, before, removed).size)
        val unrelated = GameEvent.abilityUsed(1, 1, StrixAbility.TIME_SKIP, FigureColor.WHITE,
            target.id(), null, source, to, "Ульта")
        assertTrue(StrixRewindVortexFactory().createAll(unrelated, before, after).isEmpty())
    }
}
