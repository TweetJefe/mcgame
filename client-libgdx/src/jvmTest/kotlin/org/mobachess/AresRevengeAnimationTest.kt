package org.mobachess

import game.core.Game
import game.heroes.HeroType
import game.heroes.ares.AresAbility
import game.heroes.zeus.ZeusAbility
import game.history.GameEvent
import model.FigureColor
import model.Position
import model.figures.Bishop
import model.figures.Rook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.AresRevengeEffectFactory
import org.mobachess.presentation.animation.SpriteEffectTimeline

class AresRevengeAnimationTest {
    @Test fun aRealPassiveRevengePlaysOnceEvenThoughBothPiecesHaveAlreadyDied() {
        val game = AresRevengeFixture.ready()
        val before = game.snapshot
        val ares = before.pieceAt(AresRevengeFixture.chargedSquare).id()
        val killer = before.pieceAt(AresRevengeFixture.chargedCaptor).id()
        val timeline = SpriteEffectTimeline(AresRevengeEffectFactory())
        timeline.update(game, before, 0f)
        AresRevengeFixture.capture(game)
        val after = game.snapshot
        assertTrue(after.pieces().getValue(ares).isRemoved)
        assertTrue(after.pieces().getValue(killer).isRemoved)
        val revenge = after.events().single { it.legacyKind() == GameEvent.Kind.ARES_REVENGE }
        assertEquals(ares, revenge.actorId())
        assertEquals(killer, revenge.targetId())
        timeline.update(game, after, 0f)
        timeline.update(game, after, 0f)
        val spirit = timeline.active.single().effect
        assertEquals(AresRevengeFixture.chargedSquare, spirit.square)
        assertTrue(spirit.opacity > 0f && spirit.opacity < 1f)
        assertTrue(spirit.blendFrames && spirit.fadeInSeconds > 0f && spirit.fadeOutSeconds > 0f)
        assertEquals(128f, spirit.size, 0f)
        val retained = timeline.retainedPieces(16).single()
        assertEquals(killer, retained.id())
        assertEquals(AresRevengeFixture.chargedSquare, retained.position())
        assertEquals(before.pieces().getValue(killer).type(), retained.type())
        assertEquals(before.pieces().getValue(killer).hero(), retained.hero())
        assertEquals(after, game.snapshot)
        timeline.update(game, after, .799f)
        assertEquals(1, timeline.retainedPieces(16).size)
        timeline.update(game, after, .0011f)
        assertTrue(timeline.retainedPieces(16).isEmpty())
        assertEquals(1, timeline.active.size)
        assertTrue(game.snapshot.pieces().getValue(killer).isRemoved)
        assertEquals(after, game.snapshot)
        timeline.update(game, after, AresRevengeEffectFactory.DURATION)
        assertTrue(timeline.active.isEmpty())
    }

    @Test fun anUnchargedDeathAndOtherActionsDoNotSummonTheSpirit() {
        val game = AresRevengeFixture.ready(charged = false)
        val before = game.snapshot
        val timeline = SpriteEffectTimeline(AresRevengeEffectFactory())
        timeline.update(game, before, 0f)
        AresRevengeFixture.capture(game, charged = false)
        timeline.update(game, game.snapshot, 0f)
        assertTrue(timeline.active.isEmpty())
        assertFalse(game.snapshot.events().any { it.legacyKind() == GameEvent.Kind.ARES_REVENGE })
        val spear = GameEvent.abilityUsed(1, 1, AresAbility.SPEAR, FigureColor.WHITE, 1L, null,
            AresRevengeFixture.source, AresRevengeFixture.chargedSquare, "Копьё")
        assertNull(AresRevengeEffectFactory().create(spear, before, game.snapshot))
    }

    @Test fun remoteRevengeAppearsAtTheRangedKillersCellRatherThanTheAresCell() {
        val game = Game.sandbox()
        val ares = Position(1, 2)
        val zeus = Position(3, 4)
        assertTrue(game.placeEditorPiece(Bishop::class.java, HeroType.ARES, FigureColor.WHITE, ares).isSuccess)
        assertTrue(game.placeEditorPiece(Rook::class.java, HeroType.ZEUS, FigureColor.BLACK, zeus).isSuccess)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, zeus, ares, ZeusAbility.CHAIN_LIGHTNING).isSuccess)
        val before = game.snapshot
        assertTrue(game.useAbility(game.currentPlayer, zeus, null, ZeusAbility.THUNDERSTORM).isSuccess)
        val after = game.snapshot
        val event = after.events().single { it.legacyKind() == GameEvent.Kind.ARES_REVENGE }
        assertNotNull(AresRevengeEffectFactory().create(event, before, after))
        val effect = AresRevengeEffectFactory().create(event, before, after)!!
        assertEquals(zeus, effect.square)
        assertEquals(zeus, effect.pieceHold!!.piece.position())
        assertEquals(event.targetId(), effect.pieceHold!!.piece.id())
    }

    @Test fun historicalRevengeAndSessionChangesDoNotReplayOldSpirits() {
        val game = AresRevengeFixture.ready()
        val before = game.snapshot
        AresRevengeFixture.capture(game)
        val after = game.snapshot
        val loaded = SpriteEffectTimeline(AresRevengeEffectFactory())
        loaded.update(game, after, 0f)
        assertTrue(loaded.active.isEmpty())
        val live = SpriteEffectTimeline(AresRevengeEffectFactory())
        live.update(game, before, 0f)
        live.update(game, after, 0f)
        assertEquals(1, live.active.size)
        assertEquals(1, live.retainedPieces(16).size)
        live.update(Any(), after, 0f)
        assertTrue(live.active.isEmpty())
        assertTrue(live.retainedPieces(16).isEmpty())
        live.update(game, before, 0f)
        assertTrue(live.active.isEmpty())
    }
}
