package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import org.mobachess.presentation.animation.OnlineMoveTimeline

class OnlineBoxMovementTest {
    private val box = """{"id":1,"kind":"ABILITY_USED","turn_number":1,"actor_id":5,"target_id":3,"ability_id":"BOX","from_position":{"row":2,"column":2},"to_position":{"row":3,"column":3}}"""
    private val move = """{"id":2,"kind":"MOVE","turn_number":1,"actor_id":3,"from_position":{"row":3,"column":3},"to_position":{"row":3,"column":4}}"""
    private fun state(version: Long, boxed: Boolean, moved: Boolean = false) = ClientGameState.decode(
        "box", version, JsonReader().parse("""{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":$moved,
        "pieces":[{"id":3,"side":"WHITE","body":"KNIGHT","position":{"row":3,"column":${if(moved) 4 else 3}},"boxed":$boxed,"move_available":${!moved}},
        {"id":5,"side":"WHITE","body":"KNIGHT","position":{"row":2,"column":2},"hero_id":"CLOWNGANGER"}],
        "events":[${if(boxed) box else ""}${if(moved) ",$move" else ""}],"clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}"""))

    @Test fun movementEndsStationaryBoxRevealAndKeepsBoxAppearanceInFlight() {
        val before = state(1, false); val boxed = state(2, true); val moved = state(3, true, true)
        val effects = OnlineAbilityTimeline(); effects.accept(null, before); effects.accept(before, boxed)
        assertEquals("BOX", effects.terrainActive.single().ability)
        effects.accept(boxed, moved)
        assertTrue(effects.terrainActive.isEmpty())
        val moves = OnlineMoveTimeline(); moves.accept(null, boxed); moves.accept(boxed, moved)
        assertTrue(moves.active.single().piece.boxed)
    }

    @Test fun draggingCanFinishRevealWithoutChangingConfirmedState() {
        val before = state(1, false); val boxed = state(2, true)
        val effects = OnlineAbilityTimeline(); effects.accept(null, before); effects.accept(before, boxed)
        effects.finishBoxReveal(3)
        assertTrue(effects.terrainActive.isEmpty())
        assertTrue(boxed.pieces.first().boxed)
        assertEquals(3, boxed.pieces.first().position.column)
    }

    @Test fun combinedBoxAndMoveSnapshotDoesNotReplayRevealOnOldSquare() {
        val before = state(1, false); val after = state(3, true, true)
        val effects = OnlineAbilityTimeline(); effects.accept(null, before); effects.accept(before, after)
        assertTrue(effects.terrainActive.none { it.ability == "BOX" })
        val moves = OnlineMoveTimeline(); moves.accept(null, before); moves.accept(before, after)
        assertTrue(moves.active.single().piece.boxed)
    }
}
