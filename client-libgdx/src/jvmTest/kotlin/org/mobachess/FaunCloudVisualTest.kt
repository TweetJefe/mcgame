package org.mobachess

import game.core.Game
import game.heroes.AbilityRequest
import game.heroes.HeroType
import game.heroes.faun.FaunAbility
import game.heroes.ginseng.GinsengAbility
import model.FigureColor
import model.Position
import model.figures.Bishop
import model.figures.Knight
import model.figures.Rook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.FaunCloudArt
import org.mobachess.presentation.animation.FaunCloudTimeline

class FaunCloudVisualTest {
    private val source = Position(1, 1)
    private val center = Position(3, 3)
    private fun game(): Game = Game.sandbox().also {
        assertTrue(it.placeEditorPiece(Knight::class.java, HeroType.FAUN, FigureColor.WHITE, source).isSuccess)
    }

    @Test fun cloudsAppearAfterTheBottleHitsAndPersistUntilTheEngineRemovesTheArea() {
        val game = game()
        assertTrue(game.placeEditorPiece(Rook::class.java, HeroType.NONE, FigureColor.BLACK, center).isSuccess)
        val timeline = FaunCloudTimeline()
        timeline.update(game, game.snapshot, 0f)
        assertFalse(game.useAbility(game.currentPlayer, source, Position(4, 1), FaunAbility.CLOUD).isSuccess)
        timeline.update(game, game.snapshot, 0f)
        assertTrue(timeline.throws.isEmpty())
        assertTrue(game.useAbility(game.currentPlayer, source, center, FaunAbility.CLOUD).isSuccess)
        val confirmed = game.snapshot
        timeline.update(game, confirmed, 0f)
        timeline.update(game, confirmed, 0f)
        assertEquals(source, timeline.throws.single().origin)
        assertEquals(center, timeline.throws.single().cloud.center())
        assertEquals(9, timeline.patches.single().cells.size)
        assertTrue(center in timeline.patches.single().cells)
        timeline.update(game, confirmed, FaunCloudArt.FLIGHT_SECONDS - .001f)
        assertEquals(0f, timeline.patches.single().growth, 0f)
        timeline.update(game, confirmed, .2f)
        assertTrue(timeline.patches.single().growth in .01f.. .99f)
        timeline.update(game, confirmed, 10f)
        assertTrue(timeline.throws.isEmpty())
        assertEquals(1f, timeline.patches.single().growth, 0f)
        assertEquals(confirmed, game.snapshot)
        repeat(6) { assertTrue(game.endTurn(game.currentPlayer).isSuccess) }
        timeline.update(game, game.snapshot, 0f)
        assertTrue(timeline.patches.isEmpty())
    }

    @Test fun edgesAreClippedAndLoadingRestoresCloudsWithoutThrowingAnotherBottle() {
        for ((target, count) in listOf(Position(0, 0) to 4, Position(0, 1) to 6, center to 9)) {
            val game = game()
            val initial = game.snapshot
            assertTrue(game.useAbility(game.currentPlayer, source, target, FaunAbility.CLOUD).isSuccess)
            val saved = game.snapshot
            val loaded = FaunCloudTimeline()
            loaded.update(game, saved, 0f)
            assertTrue(loaded.throws.isEmpty())
            assertEquals(count, loaded.patches.single().cells.size)
            assertEquals(1f, loaded.patches.single().growth, 0f)
            loaded.update(game, initial, 0f)
            assertTrue(loaded.patches.isEmpty())
            loaded.update(game, saved, 0f)
            assertEquals(1, loaded.throws.size)
            loaded.update(Any(), saved, 0f)
            assertTrue(loaded.throws.isEmpty())
            assertEquals(1f, loaded.patches.single().growth, 0f)
        }
    }

    @Test fun copiedCloudUsesGinsengAsTheThrowerAndKeepsBothAreasIndependent() {
        val game = game()
        val copier = Position(6, 6)
        val copiedCenter = Position(6, 4)
        assertTrue(game.placeEditorPiece(Bishop::class.java, HeroType.GINSENG, FigureColor.BLACK, copier).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, source, center, FaunAbility.CLOUD).isSuccess)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, copier, source, GinsengAbility.COPY_SPELL).isSuccess)
        repeat(2) { assertTrue(game.endTurn(game.currentPlayer).isSuccess) }
        val timeline = FaunCloudTimeline()
        timeline.update(game, game.snapshot, 0f)
        assertTrue(game.useAbility(game.currentPlayer, AbilityRequest(copier, FaunAbility.CLOUD, copiedCenter, null, true)).isSuccess)
        timeline.update(game, game.snapshot, 0f)
        assertEquals(copier, timeline.throws.single().origin)
        assertEquals(copiedCenter, timeline.throws.single().cloud.center())
        assertEquals(2, timeline.patches.size)
        assertEquals(1f, timeline.patches.single { it.cloud.center() == center }.growth, 0f)
        assertEquals(0f, timeline.patches.single { it.cloud.center() == copiedCenter }.growth, 0f)
    }
}
