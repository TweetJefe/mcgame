package org.mobachess

import game.core.Game
import game.heroes.AbilityRequest
import game.heroes.HeroType
import game.heroes.faun.FaunAbility
import game.heroes.ginseng.GinsengAbility
import game.heroes.shiva.ShivaAbility
import model.FigureColor
import model.Position
import model.figures.Bishop
import model.figures.Knight
import model.figures.Rook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.FaunInvisibilityEffectFactory
import org.mobachess.presentation.animation.FaunInvisibilityVisuals
import org.mobachess.presentation.animation.SpriteEffectTimeline

class FaunInvisibilityVisualTest {
    private val square = Position(3, 3)
    private val concealTime = (FaunInvisibilityVisuals.CONCEAL_FRAME - 1) / 16f * FaunInvisibilityVisuals.DURATION

    private fun game(side: FigureColor = FigureColor.WHITE): Game = Game.sandbox().also {
        assertTrue(it.placeEditorPiece(Knight::class.java, HeroType.FAUN, side, square).isSuccess)
        if (side == FigureColor.BLACK) assertTrue(it.endTurn(it.currentPlayer).isSuccess)
    }

    @Test fun theOwnerSeesANormalModelUntilCoveredThenASemiTransparentOneForBothColors() {
        for (side in listOf(FigureColor.WHITE, FigureColor.BLACK)) {
            val game = game(side)
            val timeline = SpriteEffectTimeline(FaunInvisibilityEffectFactory())
            timeline.update(game, game.snapshot, 0f)
            assertTrue(game.useAbility(game.currentPlayer, square, null, FaunAbility.INVISIBILITY).isSuccess)
            val confirmed = game.snapshot
            val piece = confirmed.pieceAt(square)
            assertTrue(confirmed.faun().invisible().containsKey(piece.id()))
            timeline.update(game, confirmed, 0f)
            assertEquals(1f, FaunInvisibilityVisuals.opacity(confirmed, piece, timeline.active), 0f)
            timeline.update(game, confirmed, concealTime - .001f)
            assertEquals(1f, FaunInvisibilityVisuals.opacity(confirmed, piece, timeline.active), 0f)
            timeline.update(game, confirmed, .002f)
            assertEquals(FaunInvisibilityVisuals.OWNER_OPACITY, FaunInvisibilityVisuals.opacity(confirmed, piece, timeline.active), 0f)
            timeline.update(game, confirmed, 2f)
            assertTrue(timeline.active.isEmpty())
            assertEquals(FaunInvisibilityVisuals.OWNER_OPACITY, FaunInvisibilityVisuals.opacity(confirmed, piece, timeline.active), 0f)
            assertEquals(confirmed, game.snapshot)
            // Новый скилл раскрывает героя, несмотря на незавершённую визуальную историю.
            assertTrue(game.useAbility(game.currentPlayer, square, Position(1, 1), FaunAbility.CLOUD).isSuccess)
            assertEquals(1f, FaunInvisibilityVisuals.opacity(game.snapshot, game.getPieceState(square), timeline.active), 0f)
        }
    }

    @Test fun anOpponentSeesTheCasterUntilTheCloudCoversItAndLotusStillRevealsIt() {
        val game = game()
        val shiva = Position(3, 5)
        assertTrue(game.placeEditorPiece(Rook::class.java, HeroType.SHIVA, FigureColor.BLACK, shiva).isSuccess)
        val timeline = SpriteEffectTimeline(FaunInvisibilityEffectFactory())
        timeline.update(game, game.snapshot, 0f)
        assertTrue(game.useAbility(game.currentPlayer, square, null, FaunAbility.INVISIBILITY).isSuccess)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        val enemyView = game.snapshot
        val piece = enemyView.pieceAt(square)
        timeline.update(game, enemyView, 0f)
        assertEquals(1f, FaunInvisibilityVisuals.opacity(enemyView, piece, timeline.active), 0f)
        timeline.update(game, enemyView, concealTime + .001f)
        assertEquals(0f, FaunInvisibilityVisuals.opacity(enemyView, piece, timeline.active), 0f)
        assertTrue(game.useAbility(game.currentPlayer, shiva, Position(3, 4), ShivaAbility.LOTUS).isSuccess)
        assertEquals(1f, FaunInvisibilityVisuals.opacity(game.snapshot, piece, timeline.active), 0f)
        assertTrue(game.snapshot.faun().invisible().containsKey(piece.id()))
        repeat(6) { assertTrue(game.endTurn(game.currentPlayer).isSuccess) }
        assertFalse(game.snapshot.faun().invisible().containsKey(piece.id()))
        assertEquals(1f, FaunInvisibilityVisuals.opacity(game.snapshot, game.getPieceState(square), emptyList()), 0f)
    }

    @Test fun loadingAndResetDoNotReplayTheCloudOrRevealAnInvisibleEnemy() {
        val game = game()
        val initial = game.snapshot
        val timeline = SpriteEffectTimeline(FaunInvisibilityEffectFactory())
        timeline.update(game, initial, 0f)
        assertTrue(game.useAbility(game.currentPlayer, square, null, FaunAbility.INVISIBILITY).isSuccess)
        timeline.update(game, game.snapshot, 0f)
        assertEquals(1, timeline.active.size)
        timeline.update(Any(), game.snapshot, 0f)
        assertTrue(timeline.active.isEmpty())
        assertEquals(FaunInvisibilityVisuals.OWNER_OPACITY, FaunInvisibilityVisuals.opacity(game.snapshot, game.getPieceState(square), timeline.active), 0f)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        val loaded = SpriteEffectTimeline(FaunInvisibilityEffectFactory())
        loaded.update(game, game.snapshot, 0f)
        assertEquals(0f, FaunInvisibilityVisuals.opacity(game.snapshot, game.getPieceState(square), loaded.active), 0f)
        loaded.update(game, initial, 0f)
        assertTrue(loaded.active.isEmpty())
    }

    @Test fun copiedInvisibilityAnimatesAndFadesGinsengWithoutChangingItsIdentity() {
        val game = game()
        val copier = Position(5, 5)
        assertTrue(game.placeEditorPiece(Bishop::class.java, HeroType.GINSENG, FigureColor.BLACK, copier).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, square, null, FaunAbility.INVISIBILITY).isSuccess)
        // Лотус позволяет законно выбрать скрытого врага при копировании.
        val shiva = Position(3, 5)
        assertTrue(game.placeEditorPiece(Rook::class.java, HeroType.SHIVA, FigureColor.BLACK, shiva).isSuccess)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, shiva, Position(3, 4), ShivaAbility.LOTUS).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, copier, square, GinsengAbility.COPY_SPELL).isSuccess)
        repeat(2) { assertTrue(game.endTurn(game.currentPlayer).isSuccess) }
        val timeline = SpriteEffectTimeline(FaunInvisibilityEffectFactory())
        timeline.update(game, game.snapshot, 0f)
        assertTrue(game.useAbility(game.currentPlayer, AbilityRequest(copier, FaunAbility.INVISIBILITY, null, null, true)).isSuccess)
        timeline.update(game, game.snapshot, 0f)
        val piece = game.getPieceState(copier)
        assertEquals(HeroType.GINSENG, piece.hero())
        assertEquals(copier, timeline.active.single().effect.square)
        timeline.update(game, game.snapshot, concealTime + .001f)
        assertEquals(FaunInvisibilityVisuals.OWNER_OPACITY, FaunInvisibilityVisuals.opacity(game.snapshot, piece, timeline.active), 0f)
    }
}
