package org.mobachess

import game.heroes.AbilityRequest
import game.heroes.ginseng.GinsengAbility
import game.heroes.zeus.ZeusAbility
import game.history.GameEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.LightningBeam
import org.mobachess.presentation.animation.LightningPlanFactory
import org.mobachess.presentation.animation.LightningPlane
import org.mobachess.presentation.animation.LightningTimeline
import org.mobachess.presentation.animation.ZeusLightningPlanFactory

class ZeusAnimationTest {
    private val factory = ZeusLightningPlanFactory()

    @Test fun chainFollowsTheConfirmedHitOrderStartingAtZeusAndStopsAtAnActualKill() {
        val game = ZeusAnimationFixture.game()
        val before = game.snapshot
        ZeusAnimationFixture.chain(game)
        val after = game.snapshot
        val event = after.events().last { it.isAbility(ZeusAbility.CHAIN_LIGHTNING) }
        val hits = after.events().filter { it.sequence() > event.sequence() && it.legacyKind() == GameEvent.Kind.LIGHTNING_HIT }
        val beams = factory.create(event, before, after)
        assertEquals(3, beams.size)
        assertEquals(hits.map { it.to() }, beams.map { it.to })
        assertEquals(ZeusAnimationFixture.source, beams.first().from)
        assertEquals(beams.dropLast(1).map { it.to }, beams.drop(1).map { it.from })
        assertTrue(beams.all { it.plane == LightningPlane.GROUND })
        assertTrue(beams.zipWithNext().all { (a, b) -> b.delay > a.delay })
        ZeusAnimationFixture.chain(game)
        val charged = game.snapshot
        ZeusAnimationFixture.chain(game)
        val killed = game.snapshot
        val lastCast = killed.events().last { it.isAbility(ZeusAbility.CHAIN_LIGHTNING) }
        assertEquals(1, factory.create(lastCast, charged, killed).size)
        assertEquals(null, game.getPieceState(ZeusAnimationFixture.targets.first()))
    }

    @Test fun ultimateIncludesTheKilledTargetAndAlternatesSingleAndPairedGroupsWithoutChangingGameRandomness() {
        for (count in 1..3) {
            val game = ZeusAnimationFixture.game(count)
            ZeusAnimationFixture.chain(game)
            val before = game.snapshot
            val actor = before.pieceAt(ZeusAnimationFixture.source).id()
            val ids = before.lightning().charges().keys.filter { it.casterId() == actor }.map { it.targetId() }.toSet()
            assertTrue(game.useAbility(game.currentPlayer, ZeusAnimationFixture.source, null, ZeusAbility.THUNDERSTORM).isSuccess)
            val after = game.snapshot
            val event = after.events().last { it.isAbility(ZeusAbility.THUNDERSTORM) }
            val beams = factory.create(event, before, after)
            assertEquals(ids, beams.map { it.targetId }.toSet())
            assertTrue(beams.all { it.plane == LightningPlane.SKY && it.from == null })
            val groups = beams.groupBy { it.delay }.toSortedMap().values.toList()
            assertTrue(groups.all { it.size in 1..2 })
            if (count == 3) assertEquals(setOf(1, 2), groups.map { it.size }.toSet())
            if (count == 2) assertEquals(2, groups.size)
            assertTrue(groups.zipWithNext().all { (a, b) -> a.first().delay + a.first().duration < b.first().delay })
            assertEquals(beams, factory.create(event, before, after))
            assertEquals(after, game.snapshot)
        }
    }

    @Test fun ultimateVictimStaysVisibleUntilItsOwnLightningReachesTheCell() {
        for (count in 1..3) {
            val game = ZeusAnimationFixture.game(count)
            ZeusAnimationFixture.chain(game)
            val before = game.snapshot
            val timeline = LightningTimeline()
            timeline.update(game, before, 0f)
            assertTrue(game.useAbility(game.currentPlayer, ZeusAnimationFixture.source, null, ZeusAbility.THUNDERSTORM).isSuccess)
            val after = game.snapshot
            timeline.update(game, after, 0f)
            val killed = after.events().last { it.legacyKind() == GameEvent.Kind.LIGHTNING_CAPTURE }
            val victim = timeline.retainedPieces().single()
            assertEquals(killed.targetId(), victim.id())
            assertEquals(killed.to(), victim.position())
            assertEquals(before.pieces().getValue(victim.id()).type(), victim.type())
            assertTrue(after.pieces().getValue(victim.id()).isRemoved)
            val strike = timeline.active.single { it.beam.targetId == victim.id() }.beam
            assertEquals(1, timeline.active.count { it.beam.victimUntilImpact != null })
            timeline.update(game, after, strike.delay + LightningBeam.TRAVEL_SECONDS - .001f)
            assertEquals(listOf(victim), timeline.retainedPieces())
            timeline.update(game, after, .002f)
            assertTrue(timeline.retainedPieces().isEmpty())
            assertTrue(timeline.active.any { it.beam.targetId == victim.id() && it.visible })
            assertEquals(after, game.snapshot)
            timeline.update(game, after, 5f)
            assertTrue(timeline.active.isEmpty())
        }
    }

    @Test fun aLaterVictimWaitsThroughOtherStrikesAndResetClearsItsVisualHold() {
        val game = ZeusAnimationFixture.game()
        ZeusAnimationFixture.chain(game)
        val before = game.snapshot
        // Поздняя группа проверяет, что начало чужой молнии не скрывает жертву заранее.
        val delayed = LightningPlanFactory { event, start, end ->
            factory.create(event, start, end).map { beam ->
                beam.copy(delay = if (beam.victimUntilImpact != null) .5f else 0f)
            }
        }
        val timeline = LightningTimeline(delayed)
        timeline.update(game, before, 0f)
        assertTrue(game.useAbility(game.currentPlayer, ZeusAnimationFixture.source, null, ZeusAbility.THUNDERSTORM).isSuccess)
        val after = game.snapshot
        timeline.update(game, after, 0f)
        timeline.update(game, after, .3f)
        assertEquals(1, timeline.retainedPieces().size)
        timeline.update(game, after, .25f)
        assertEquals(1, timeline.retainedPieces().size)
        timeline.update(game, after, .02f)
        assertTrue(timeline.retainedPieces().isEmpty())
        val loaded = LightningTimeline()
        loaded.update(Any(), after, 0f)
        assertTrue(loaded.retainedPieces().isEmpty())
        timeline.update(Any(), before, 0f)
        timeline.update(Any(), after, 0f)
        assertTrue(timeline.active.isEmpty())
        assertTrue(timeline.retainedPieces().isEmpty())
    }

    @Test fun batchedSandboxCastsKeepTheirOwnHitListsAndUltimateReadsChargesBeforeItsCast() {
        val game = ZeusAnimationFixture.game()
        val timeline = LightningTimeline()
        timeline.update(game, game.snapshot, 0f)
        assertFalse(game.useAbility(game.currentPlayer, ZeusAnimationFixture.source, null, ZeusAbility.THUNDERSTORM).isSuccess)
        timeline.update(game, game.snapshot, 0f)
        assertTrue(timeline.active.isEmpty())
        ZeusAnimationFixture.chain(game)
        assertTrue(game.useAbility(game.currentPlayer, ZeusAnimationFixture.source, null, ZeusAbility.THUNDERSTORM).isSuccess)
        val after = game.snapshot
        timeline.update(game, after, 0f)
        timeline.update(game, after, 0f)
        assertEquals(3, timeline.active.count { it.beam.plane == LightningPlane.GROUND })
        assertEquals(3, timeline.active.count { it.beam.plane == LightningPlane.SKY })
        val loaded = LightningTimeline()
        loaded.update(Any(), after, 0f)
        assertTrue(loaded.active.isEmpty())
        timeline.update(game, after, 5f)
        assertTrue(timeline.active.isEmpty())
        timeline.update(Any(), after, 0f)
        assertTrue(timeline.active.isEmpty())
    }

    @Test fun copiedLightningStartsAtGinsengAndEachUltimateUsesOnlyItsOwnChargePool() {
        val game = ZeusAnimationFixture.game(copier = true)
        ZeusAnimationFixture.chain(game)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, ZeusAnimationFixture.ginseng,
            ZeusAnimationFixture.source, GinsengAbility.COPY_SPELL).isSuccess)
        repeat(2) { assertTrue(game.endTurn(game.currentPlayer).isSuccess) }
        val beforeCopy = game.snapshot
        assertTrue(game.useAbility(game.currentPlayer, AbilityRequest(ZeusAnimationFixture.ginseng,
            ZeusAbility.CHAIN_LIGHTNING, ZeusAnimationFixture.whiteTarget, null, true)).isSuccess)
        val copied = game.snapshot
        val copiedCast = copied.events().last { it.isAbility(ZeusAbility.CHAIN_LIGHTNING) }
        assertTrue(copiedCast.borrowed())
        val chain = factory.create(copiedCast, beforeCopy, copied)
        assertEquals(ZeusAnimationFixture.ginseng, chain.first().from)
        assertEquals(ZeusAnimationFixture.whiteTarget, chain.first().to)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        val beforeUltimate = game.snapshot
        assertTrue(game.useAbility(game.currentPlayer, ZeusAnimationFixture.source, null, ZeusAbility.THUNDERSTORM).isSuccess)
        val afterUltimate = game.snapshot
        val ultimate = afterUltimate.events().last { it.isAbility(ZeusAbility.THUNDERSTORM) }
        assertEquals(ZeusAnimationFixture.targets.toSet(), factory.create(ultimate, beforeUltimate, afterUltimate).map { it.to }.toSet())
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer, ZeusAnimationFixture.ginseng,
            ZeusAnimationFixture.source, GinsengAbility.COPY_SPELL).isSuccess)
        repeat(2) { assertTrue(game.endTurn(game.currentPlayer).isSuccess) }
        val beforeBorrowedUltimate = game.snapshot
        assertTrue(game.useAbility(game.currentPlayer, AbilityRequest(ZeusAnimationFixture.ginseng,
            ZeusAbility.THUNDERSTORM, null, null, true)).isSuccess)
        val afterBorrowedUltimate = game.snapshot
        val borrowedUltimate = afterBorrowedUltimate.events().last { it.isAbility(ZeusAbility.THUNDERSTORM) }
        val borrowedBeams = factory.create(borrowedUltimate, beforeBorrowedUltimate, afterBorrowedUltimate)
        assertEquals(listOf(ZeusAnimationFixture.whiteTarget), borrowedBeams.map { it.to })
        assertEquals(ZeusAnimationFixture.whiteTarget, borrowedBeams.single().victimUntilImpact!!.position())
    }
}
