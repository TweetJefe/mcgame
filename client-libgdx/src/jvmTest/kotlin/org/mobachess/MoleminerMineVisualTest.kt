package org.mobachess

import game.core.Game
import game.heroes.HeroType
import game.heroes.moleminer.MoleminerAbility
import game.visibility.VisibilityRules
import model.FigureColor
import model.Position
import model.figures.Pawn
import model.figures.Rook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.MineDetonationEffectFactory
import org.mobachess.presentation.animation.MinePlantEffectFactory
import org.mobachess.presentation.animation.MoleminerMineArt
import org.mobachess.presentation.animation.MoleminerUltimateArt
import org.mobachess.presentation.animation.SpriteEffectTimeline

class MoleminerMineVisualTest {
    @Test fun plantingIsPrivateAndEachTriggerPlaysExactlyOneExplosionAtTheMineCell() {
        val game = Game.sandbox()
        val square = Position(3, 3)
        val rook = Position(3, 6)
        assertTrue(game.placeEditorPiece(Pawn::class.java, HeroType.MOLEMINER, FigureColor.WHITE, square).isSuccess)
        assertTrue(game.placeEditorPiece(Rook::class.java, HeroType.NONE, FigureColor.BLACK, rook).isSuccess)
        val planting = SpriteEffectTimeline(MinePlantEffectFactory())
        val explosions = SpriteEffectTimeline(MineDetonationEffectFactory())
        planting.update(game, game.snapshot, 0f)
        explosions.update(game, game.snapshot, 0f)
        assertTrue(game.useAbility(game.currentPlayer, square, null, MoleminerAbility.PLANT_MINE).isSuccess)
        planting.update(game, game.snapshot, 0f)
        explosions.update(game, game.snapshot, 0f)
        assertEquals(square, planting.active.single().effect.square)
        assertEquals(game.getPieceState(square).id(), planting.active.single().effect.subjectId)
        assertTrue(explosions.active.isEmpty())
        assertTrue(VisibilityRules.mineVisible(game.snapshot, square))
        planting.update(game, game.snapshot, MoleminerMineArt.PLANT_DURATION)
        assertTrue(planting.active.isEmpty())
        assertTrue(game.moveFigure(game.currentPlayer, square, Position(4, 3)).isSuccess)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertFalse(VisibilityRules.mineVisible(game.snapshot, square))
        explosions.update(game, game.snapshot, 0f)
        assertTrue(game.moveFigure(game.currentPlayer, rook, square).isSuccess)
        val after = game.snapshot
        explosions.update(game, after, 0f)
        explosions.update(game, after, 0f)
        assertEquals(square, explosions.active.single().effect.square)
        assertEquals(MoleminerUltimateArt.EXPLOSION, explosions.active.single().effect.duration, 0f)
        assertTrue(after.mines().cells().isEmpty())
        assertEquals(after, game.snapshot)
        explosions.update(game, after, MoleminerUltimateArt.EXPLOSION)
        assertTrue(explosions.active.isEmpty())
        val loaded = SpriteEffectTimeline(MineDetonationEffectFactory())
        loaded.update(game, after, 0f)
        assertTrue(loaded.active.isEmpty())
    }
}
