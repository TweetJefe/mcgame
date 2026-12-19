package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.PocketWarriorAnimation

class PocketWarriorAnimationTest {
    private val animation = PocketWarriorAnimation()

    private fun state(version: Long, row: Int? = null, revived: Boolean = false, warrior: Boolean = true,
                      match: String = "test"): ClientGameState {
        val pawn = if (row == null) "" else """{"id":7,"side":"BLACK","body":"PAWN","pocket_warrior":$warrior,
            "position":{"row":$row,"column":3}}"""
        val birth = if (!revived) "" else """{"piece_id":7,"caster_id":2,"body":"PAWN","born_turn":2,
            "square":{"row":$row,"column":3}}"""
        return ClientGameState.decode(match, version, JsonReader().parse("""{
            "phase":"ACTIVE","viewer_side":"WHITE","active_side":"BLACK","turn_number":2,"move_used":false,
            "pieces":[$pawn],"final":{"births":[$birth]},"clock":{"white_ns":90,"black_ns":90},
            "outcome":{"finished":false}}"""))
    }

    @Test fun summonPlaysOnceEvenWithMoreSnapshots() {
        val before = state(1)
        val summoned = state(2, 5)
        animation.accept(null, before)
        animation.accept(before, summoned)
        assertEquals(0, animation.frame(7))
        animation.update(PocketWarriorAnimation.DURATION / 2)
        animation.accept(summoned, summoned)
        animation.accept(summoned, state(3, 5))
        assertEquals(8, animation.frame(7))
        animation.update(PocketWarriorAnimation.DURATION / 2)
        assertNull(animation.frame(7))
    }

    @Test fun existingRevivedAndOrdinaryPawnsDoNotPlayTheSummon() {
        val before = state(1)
        val summoned = state(2, 5)
        animation.accept(null, summoned)
        assertNull(animation.frame(7))
        for (next in listOf(summoned, state(2, 5, revived = true), state(2, 5, warrior = false),
                state(2, 5, match = "other"))) {
            animation.reset()
            if (next !== summoned) animation.accept(null, before)
            animation.accept(before, next)
            assertNull(animation.frame(7))
        }
    }

    @Test fun captureOrDisplacementInterruptsSummon() {
        for (next in listOf(state(3), state(3, 4), state(3, 5, warrior = false))) {
            val before = state(1)
            val summoned = state(2, 5)
            animation.reset()
            animation.accept(null, before)
            animation.accept(before, summoned)
            assertNotNull(animation.frame(7))
            animation.accept(summoned, next)
            assertNull(animation.frame(7))
        }
    }
}
