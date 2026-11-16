package org.mobachess

import game.core.Game
import game.heroes.HeroType
import game.heroes.strix.StrixAbility
import game.history.GameEvent
import model.FigureColor
import model.Position
import model.figures.Pawn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.presentation.animation.ScreenSpriteAnimationTimeline
import org.mobachess.presentation.animation.StrixClockAnimation
import org.mobachess.presentation.animation.StrixUltimateAnimationFactory
import kotlin.math.abs
import kotlin.math.hypot

class StrixAnimationTest {
    @Test fun clockStartsOutsideTheScreenSlowsAtCenterAndLeavesEntirelyThroughTheBottom() {
        val animation = StrixClockAnimation()
        val width = 1600f
        val height = 900f
        val start = animation.pose(0f, width, height)
        val middle = animation.pose(StrixClockAnimation.ENTER_SECONDS + .1f, width, height)
        val end = animation.pose(animation.duration, width, height)
        assertTrue(start.y + start.size * .71f < 0f)
        assertEquals(width / 2f, start.x, .001f)
        assertEquals(width / 2f, middle.x, .001f)
        assertEquals(height / 2f, middle.y, .001f)
        assertTrue(middle.size >= height / 2f)
        assertTrue(end.y + end.size * .71f < 0f)
        fun travel(a: Float, b: Float): Float {
            val from = animation.pose(a, width, height)
            val to = animation.pose(b, width, height)
            return hypot(to.x - from.x, to.y - from.y)
        }
        assertTrue(travel(.05f, .15f) > travel(.73f, .83f) * 5f)
        assertTrue(travel(1.95f, 2.05f) > travel(1.3f, 1.4f) * 5f)
        for (join in listOf(StrixClockAnimation.ENTER_SECONDS,
            StrixClockAnimation.ENTER_SECONDS + StrixClockAnimation.CENTER_SECONDS)) {
            assertTrue(travel(join - .001f, join + .001f) < .01f)
            assertTrue(abs(animation.pose(join - .001f, width, height).rotation -
                animation.pose(join + .001f, width, height).rotation) < 1f)
        }
        repeat(300) { assertTrue(animation.frameIndex(it / 60f, 16) in 0..15) }
    }

    @Test fun entryExactlyRetracesTheExitWhileRotationContinuesSmoothly() {
        val animation = StrixClockAnimation()
        for ((width, height) in listOf(1600f to 900f, 900f to 1600f)) {
            repeat(61) { tick ->
                val age = StrixClockAnimation.ENTER_SECONDS * tick / 60f
                val entering = animation.pose(age, width, height)
                val leaving = animation.pose(animation.duration - age, width, height)
                assertEquals(leaving.x, entering.x, .001f)
                assertEquals(leaving.y, entering.y, .001f)
                assertEquals(leaving.size, entering.size, .001f)
            }
        }
    }

    @Test fun entryUsesConsistentClockOrientationAndKeepsTheExistingCenterAndExitFrames() {
        val animation = StrixClockAnimation()
        repeat(51) { tick ->
            val age = tick / 60f
            assertTrue(animation.frameIndex(age, 16) in 12..15)
            val now = animation.pose(age, 1600f, 900f)
            val next = animation.pose(age + 1f / 60f, 1600f, 900f)
            assertTrue(abs(next.rotation - now.rotation) < 4f)
        }
        // После прежнего входного клипа использовался этот же цикл частиц.
        for (age in listOf(.85f, 1f, 1.25f, 1.6f, 2.05f)) {
            val step = (age * 16f).toInt()
            val previousFrame = if (step < 16) step else 12 + (step - 16) % 4
            assertEquals(previousFrame, animation.frameIndex(age, 16))
        }
    }

    @Test fun onlyConfirmedNewUltimatesPlayAndNeitherLoadingNorRejectionsReplayTheClock() {
        val game = Game.sandbox()
        val origin = Position(1, 2)
        assertTrue(game.placeEditorPiece(Pawn::class.java, HeroType.STRIX, FigureColor.WHITE, origin).isSuccess)
        val initial = game.snapshot
        val timeline = ScreenSpriteAnimationTimeline(StrixUltimateAnimationFactory())
        timeline.update(game, initial, 0f)
        assertFalse(game.useAbility(game.currentPlayer, origin, origin, StrixAbility.REWIND).isSuccess)
        timeline.update(game, game.snapshot, 0f)
        assertTrue(timeline.active.isEmpty())
        assertTrue(game.useAbility(game.currentPlayer, origin, null, StrixAbility.TIME_SKIP).isSuccess)
        val confirmed = game.snapshot
        timeline.update(game, confirmed, 0f)
        timeline.update(game, confirmed, 0f)
        assertEquals(1, timeline.active.size)
        assertEquals(confirmed, game.snapshot)
        timeline.update(game, confirmed, StrixClockAnimation().duration)
        assertTrue(timeline.active.isEmpty())
        val loaded = ScreenSpriteAnimationTimeline(StrixUltimateAnimationFactory())
        loaded.update(game, confirmed, 0f)
        assertTrue(loaded.active.isEmpty())
        timeline.update(game, initial, 0f)
        assertTrue(timeline.active.isEmpty())
        timeline.update(game, confirmed, 0f)
        assertEquals(1, timeline.active.size)
        timeline.update(Any(), confirmed, 0f)
        assertTrue(timeline.active.isEmpty())
    }

    @Test fun copiedUltimateUsesTheSameClockAndRewindDoesNot() {
        val factory = StrixUltimateAnimationFactory()
        val origin = Position(1, 2)
        val copied = GameEvent.abilityUsed(1, 1, StrixAbility.TIME_SKIP, FigureColor.WHITE,
            1L, null, origin, null, "Копия", null, true)
        assertNotNull(factory.create(copied))
        val rewind = GameEvent.abilityUsed(1, 1, StrixAbility.REWIND, FigureColor.WHITE,
            1L, 2L, origin, Position(2, 2), "Возврат")
        assertNull(factory.create(rewind))
    }
}
