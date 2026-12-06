package org.mobachess

import game.core.Game
import game.heroes.AbilityRequest
import game.heroes.HeroType
import game.heroes.chronomlin.ChronomlinAbility
import game.heroes.ginseng.GinsengAbility
import model.FigureColor
import model.Position
import model.figures.Bishop
import model.figures.Knight
import model.figures.Pawn
import model.figures.Rook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.assets.HeroFormArtCatalog
import org.mobachess.presentation.animation.ChronomlinForgeEffectFactory
import org.mobachess.presentation.animation.SpriteEffectTimeline

class ChronomlinForgeVisualTest {
    private val origin = Position(2, 2)
    private val factory = ChronomlinForgeEffectFactory()

    private fun game(side: FigureColor = FigureColor.WHITE): Game = Game.sandbox().also {
        assertTrue(it.placeEditorPiece(Pawn::class.java, HeroType.CHRONOMLIN, side, origin).isSuccess)
        if (side == FigureColor.BLACK) assertTrue(it.endTurn(it.currentPlayer).isSuccess)
    }

    @Test fun eachGradeUsesItsModelAndRevealsItWhenThePressReboundsForBothSides() {
        for (side in listOf(FigureColor.WHITE, FigureColor.BLACK)) {
            val game = game(side)
            val timeline = SpriteEffectTimeline(factory)
            timeline.update(game, game.snapshot, 0f)
            assertNull(HeroFormArtCatalog.pathFor(game.getPieceState(origin)))
            for (body in listOf(Bishop::class.java, Knight::class.java, Rook::class.java)) {
                val old = game.getPieceState(origin)
                assertTrue(game.useAbility(game.currentPlayer, origin, null, ChronomlinAbility.EVOLVE).isSuccess)
                val after = game.snapshot
                val actual = game.getPieceState(origin)
                assertEquals(body, actual.type())
                val path = HeroFormArtCatalog.pathFor(actual)!!
                assertTrue(path.endsWith("chrono_${body.simpleName.lowercase()}.png"))
                assertNotNull(HeroFormArtCatalog.framing[path])
                timeline.update(game, after, 0f)
                assertEquals(old.type(), timeline.modelFor(actual, 16).type())
                val effect = timeline.active.single().effect
                assertEquals(origin, effect.square)
                val motion = effect.verticalMotion!!
                assertTrue(motion.offset(0f) > motion.offset(.2f))
                assertEquals(0f, motion.offset(.5f), 0f)
                assertTrue(motion.offset(.85f) > 0f)
                val reveal = (ChronomlinForgeEffectFactory.REVEAL_FRAME - 1) / 16f * effect.duration
                timeline.update(game, after, reveal - .001f)
                assertEquals(old.type(), timeline.modelFor(actual, 16).type())
                timeline.update(game, after, .002f)
                assertEquals(actual, timeline.modelFor(actual, 16))
                assertEquals(after, game.snapshot)
                timeline.update(game, after, effect.duration)
                assertTrue(timeline.active.isEmpty())
                assertEquals(actual, timeline.modelFor(actual, 16))
            }
            assertFalse(game.useAbility(game.currentPlayer, origin, null, ChronomlinAbility.EVOLVE).isSuccess)
            timeline.update(game, game.snapshot, 0f)
            assertTrue(timeline.active.isEmpty())
        }
    }

    @Test fun batchedEvolutionsKeepTheRealIntermediateFormsAndDoNotReplayOnLoadOrReset() {
        val game = game()
        val initial = game.snapshot
        val timeline = SpriteEffectTimeline(factory)
        timeline.update(game, initial, 0f)
        repeat(3) { assertTrue(game.useAbility(game.currentPlayer, origin, null, ChronomlinAbility.EVOLVE).isSuccess) }
        val after = game.snapshot
        timeline.update(game, after, 0f)
        val changes = timeline.active.map { it.effect.modelChange!! }
        assertEquals(listOf(Pawn::class.java, Bishop::class.java, Knight::class.java), changes.map { it.before.type() })
        assertEquals(listOf(Bishop::class.java, Knight::class.java, Rook::class.java), changes.map { it.after.type() })
        assertEquals(Pawn::class.java, timeline.modelFor(game.getPieceState(origin), 16).type())
        timeline.update(game, after, 1.2f)
        assertEquals(Rook::class.java, timeline.modelFor(game.getPieceState(origin), 16).type())
        timeline.update(game, initial, 0f)
        assertTrue(timeline.active.isEmpty())
        timeline.update(game, after, 0f)
        assertEquals(3, timeline.active.size)
        timeline.update(Any(), after, 0f)
        assertTrue(timeline.active.isEmpty())
        val loaded = SpriteEffectTimeline(factory)
        loaded.update(game, after, 0f)
        assertTrue(loaded.active.isEmpty())
        assertNotNull(HeroFormArtCatalog.pathFor(game.getPieceState(origin)))
    }

    @Test fun borrowedEvolutionUsesThePressButPreservesGinsengIdentityAndArt() {
        val game = game()
        val copier = Position(5, 5)
        assertTrue(game.placeEditorPiece(Bishop::class.java, HeroType.GINSENG, FigureColor.BLACK, copier).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, origin, null, ChronomlinAbility.EVOLVE).isSuccess)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, copier, origin, GinsengAbility.COPY_SPELL).isSuccess)
        repeat(2) { assertTrue(game.endTurn(game.currentPlayer).isSuccess) }
        val timeline = SpriteEffectTimeline(factory)
        timeline.update(game, game.snapshot, 0f)
        assertTrue(game.useAbility(game.currentPlayer,
            AbilityRequest(copier, ChronomlinAbility.EVOLVE, null, null, true)).isSuccess)
        timeline.update(game, game.snapshot, 0f)
        val actual = game.getPieceState(copier)
        assertEquals(Knight::class.java, actual.type())
        assertEquals(HeroType.GINSENG, actual.hero())
        assertEquals(copier, timeline.active.single().effect.square)
        assertEquals(Bishop::class.java, timeline.modelFor(actual, 16).type())
        assertNull(HeroFormArtCatalog.pathFor(actual))
    }
}
