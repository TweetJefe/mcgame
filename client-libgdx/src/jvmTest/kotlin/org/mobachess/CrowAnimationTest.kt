package org.mobachess

import game.core.Game
import game.heroes.HeroType
import game.heroes.bountycrow.BountyCrowAbility
import game.history.GameEvent
import model.FigureColor
import model.figures.Pawn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.CrowBountyEffectFactory
import org.mobachess.presentation.animation.CrowUltimateAnimation
import org.mobachess.presentation.animation.CrowUltimateAnimationFactory
import org.mobachess.presentation.animation.ScreenSpriteAnimationTimeline
import org.mobachess.presentation.animation.SpriteEffectTimeline
import kotlin.math.abs

class CrowAnimationTest {
    @Test fun wantedAppearsOnTheMarkedEnemyAndDoesNotReplayForRejectedOrRepeatedRequests() {
        for (side in listOf(FigureColor.WHITE, FigureColor.BLACK)) {
            val game = CrowAnimationFixture.ready(side)
            val timeline = SpriteEffectTimeline(CrowBountyEffectFactory())
            val before = game.snapshot
            timeline.update(game, before, 0f)
            assertFalse(game.useAbility(game.currentPlayer, CrowAnimationFixture.source,
                CrowAnimationFixture.ally, BountyCrowAbility.BOUNTY).isSuccess)
            timeline.update(game, game.snapshot, 0f)
            assertTrue(timeline.active.isEmpty())
            assertTrue(game.useAbility(game.currentPlayer, CrowAnimationFixture.source,
                CrowAnimationFixture.target, BountyCrowAbility.BOUNTY).isSuccess)
            val confirmed = game.snapshot
            timeline.update(game, confirmed, 0f)
            timeline.update(game, confirmed, 0f)
            val poster = timeline.active.single().effect
            assertEquals(CrowAnimationFixture.target, poster.square)
            assertTrue(poster.blendFrames)
            assertTrue(poster.fadeInSeconds > 0f && poster.fadeOutSeconds > 0f)
            assertEquals(confirmed, game.snapshot)
            timeline.update(game, confirmed, poster.duration)
            assertTrue(timeline.active.isEmpty())
            timeline.update(Any(), confirmed, 0f)
            assertTrue(timeline.active.isEmpty())
        }
    }

    @Test fun successfulGoldTheftPlaysTheGlobalEffectButAnEmptyWalletDoesNot() {
        val empty = Game.sandbox()
        assertTrue(empty.placeEditorPiece(Pawn::class.java, HeroType.BOUNTY_CROW,
            FigureColor.WHITE, CrowAnimationFixture.source).isSuccess)
        val timeline = ScreenSpriteAnimationTimeline(CrowUltimateAnimationFactory())
        timeline.update(empty, empty.snapshot, 0f)
        assertFalse(empty.useAbility(empty.currentPlayer, CrowAnimationFixture.source, null, BountyCrowAbility.STEAL).isSuccess)
        timeline.update(empty, empty.snapshot, 0f)
        assertTrue(timeline.active.isEmpty())
        for (side in listOf(FigureColor.WHITE, FigureColor.BLACK)) {
            val game = CrowAnimationFixture.ready(side)
            timeline.update(game, game.snapshot, 0f)
            val balance = game.economy.balanceHalves(side)
            assertTrue(game.useAbility(game.currentPlayer, CrowAnimationFixture.source, null, BountyCrowAbility.STEAL).isSuccess)
            assertTrue(game.economy.balanceHalves(side) > balance)
            timeline.update(game, game.snapshot, 0f)
            timeline.update(game, game.snapshot, 0f)
            assertEquals(1, timeline.active.size)
            val loaded = ScreenSpriteAnimationTimeline(CrowUltimateAnimationFactory())
            loaded.update(Any(), game.snapshot, 0f)
            assertTrue(loaded.active.isEmpty())
            timeline.update(game, game.snapshot, CrowUltimateAnimation().duration)
            assertTrue(timeline.active.isEmpty())
        }
    }

    @Test fun globalEffectStaysCenteredAndScaleOpacityAndFrameBlendingRemainContinuous() {
        val animation = CrowUltimateAnimation()
        val start = animation.pose(0f, 1600f, 900f)
        val center = animation.pose(.9f, 1600f, 900f)
        val end = animation.pose(animation.duration, 1600f, 900f)
        assertEquals(0f, start.opacity, .00001f)
        assertEquals(1f, center.opacity, .00001f)
        assertEquals(0f, end.opacity, .00001f)
        assertTrue(center.size > 450f)
        for (tick in 0..216) {
            val age = tick / 120f
            val pose = animation.pose(age, 1600f, 900f)
            val next = animation.pose(age + 1f / 120f, 1600f, 900f)
            assertEquals(800f, pose.x, .00001f)
            assertEquals(450f, pose.y, .00001f)
            assertTrue(abs(next.opacity - pose.opacity) < .08f)
            assertTrue(abs(next.size - pose.size) < 4f)
            val sample = animation.frameSample(age, 16)
            assertTrue(sample.current in 0..15 && sample.next in 0..15)
            assertTrue(sample.blend in 0f..1f)
        }
        fun framePosition(age: Float): Float {
            val sample = animation.frameSample(age, 16)
            return sample.current + (sample.next - sample.current) * sample.blend
        }
        for (frame in 1..14) {
            val boundary = frame * animation.duration / 15
            assertTrue(abs(framePosition(boundary + .0001f) - framePosition(boundary - .0001f)) < .001f)
        }
        assertTrue(animation.frameSample(.055f, 16).blend > 0f)
    }

    @Test fun copiedAbilitiesUseTheSameEffects() {
        val game = CrowAnimationFixture.ready()
        val snapshot = game.snapshot
        val actor = snapshot.pieceAt(CrowAnimationFixture.source).id()
        val target = snapshot.pieceAt(CrowAnimationFixture.target).id()
        val bounty = GameEvent.abilityUsed(1, 1, BountyCrowAbility.BOUNTY, FigureColor.WHITE,
            actor, target, CrowAnimationFixture.source, CrowAnimationFixture.target, "Копия", null, true)
        val steal = GameEvent.abilityUsed(1, 1, BountyCrowAbility.STEAL, FigureColor.WHITE,
            actor, null, CrowAnimationFixture.source, null, "Копия", null, true)
        assertEquals(CrowAnimationFixture.target, CrowBountyEffectFactory().create(bounty, snapshot, snapshot)?.square)
        assertNotNull(CrowUltimateAnimationFactory().create(steal))
    }
}
