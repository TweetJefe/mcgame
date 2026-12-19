package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSquare
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import org.mobachess.presentation.animation.OnlineClownSplit
import org.mobachess.render.ClownSplitRenderer

class OnlineClownSplitTest {
    private fun state(version: Long, owner: String = "BLACK", reverse: Boolean = false,
                      incomplete: Boolean = false, moved: Boolean = false): ClientGameState {
        val viewer = if (owner == "BLACK") "WHITE" else "BLACK"
        fun piece(id: Int, row: Int, col: Int) = """{"id":$id,"side":"$owner","body":"KNIGHT",
            "hero_id":"CLOWNGANGER","position":{"row":$row,"column":$col}}"""
        val pair = listOf(piece(101, 5, 2), piece(102, if (moved) 4 else 5, 4))
        val pieces = when {
            version == 1L -> piece(3, 3, 3)
            incomplete -> pair.first()
            reverse -> pair.reversed().joinToString(",")
            else -> pair.joinToString(",")
        }
        val events = if (version == 1L) "" else """{"id":3,"kind":"MECHANIC_EFFECT","turn_number":1,
            "effect_type":"clown.split","from_position":{"row":3,"column":3},"effect_attributes":{"cells":"5,2;5,4"}}"""
        return ClientGameState.decode("clown", version, JsonReader().parse("""{
            "phase":"ACTIVE","viewer_side":"$viewer","active_side":"$viewer","turn_number":2,"move_used":false,
            "pieces":[$pieces],"events":[$events],"clock":{"white_ns":90,"black_ns":90},"outcome":{"finished":false}}
        """))
    }

    @Test fun oneSynchronizedSplitForEitherSideRegardlessOfAliasOrder() {
        for (owner in listOf("BLACK", "WHITE")) for (reverse in listOf(false, true)) {
            val timeline = OnlineAbilityTimeline()
            val before = state(1, owner)
            val after = state(2, owner, reverse)
            timeline.accept(null, before)
            timeline.accept(before, after)
            timeline.update(.4f)
            timeline.accept(after, after)
            timeline.accept(after, state(3, owner))
            val effect = timeline.terrainActive.single()
            assertEquals(OnlineClownSplit.EFFECT, effect.ability)
            assertNull(effect.actor)
            assertEquals(before.pieces.single(), effect.priorActor)
            assertEquals(listOf(OnlineSquare(5, 2), OnlineSquare(5, 4)), effect.resultingSubjects.map { it.position })
            assertEquals(.4f, effect.age, .001f)
            assertEquals(ClownSplitRenderer.DURATION, effect.duration, .001f)
            timeline.update(.46f)
            assertFalse(timeline.busy)
            timeline.reset()
            timeline.accept(before, after)
            assertFalse(timeline.busy)
        }
    }

    @Test fun noPartialSplitOrGhostsAfterMoveOrCapture() {
        val before = state(1)
        val after = state(2)
        val timeline = OnlineAbilityTimeline()
        timeline.accept(null, before)
        timeline.accept(before, state(2, incomplete = true))
        assertFalse(timeline.busy)
        for (next in listOf(state(3, moved = true), state(3, incomplete = true))) {
            timeline.reset()
            timeline.accept(null, before)
            timeline.accept(before, after)
            assertTrue(timeline.busy)
            timeline.accept(after, next)
            assertFalse(timeline.busy)
        }
    }
}
