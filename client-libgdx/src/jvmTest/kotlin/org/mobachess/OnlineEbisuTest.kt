package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.ClientStateReducer
import org.mobachess.presentation.animation.OnlineAbilityTimeline

class OnlineEbisuTest {
    private fun state(version: Long, event: String = "", targetColumn: Int = 5, swallow: Boolean = false) = ClientGameState.decode("m", version, JsonReader().parse("""
      {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":false,"ability_used":${version > 1},
       "pieces":[{"id":2,"side":"WHITE","body":"ROOK","hero_id":"PUDGE","hero_name":"Ebisu","position":{"row":3,"column":3},
         "cooldown":2,"ultimate_charge":2,"stored_piece_id":${if (swallow) "4" else "null"},
         "abilities":[{"id":"HOOK","display_name":"Хук","selection":"SQUARE","available":false,"code":"COOLDOWN"}]}
         ${if (swallow) "" else "," + """{"id":4,"side":"BLACK","body":"PAWN","position":{"row":3,"column":$targetColumn}}"""}],
       "events":[$event],"economy":{"white_halves":5,"black_halves":2},
       "clock":{"white_ns":100,"black_ns":100,"running_side":"WHITE"},"outcome":{"finished":false}}
    """))
    private fun event(id: Int, ability: String = "HOOK") = """{"id":$id,"kind":"ABILITY_USED","turn_number":1,"actor_id":2,"target_id":4,
       "from_position":{"row":3,"column":3},"to_position":{"row":3,"column":5},"ability_id":"$ability","cause":null}"""
    @Test fun serverMetadataAndCollectionsArePreserved() {
        val state = state(1)
        assertEquals("Ebisu", state.pieces.first().heroName)
        assertEquals("COOLDOWN", state.pieces.first().abilities.single().code)
        assertEquals(5, state.economy.whiteHalves)
        try { (state.pieces.first().abilities as MutableList).clear(); fail("Mutable abilities") } catch (_: UnsupportedOperationException) { }
    }
    @Test fun hookUsesConfirmedLandingAndNeverMutatesSnapshot() {
        val before = state(1); val after = state(2, event(1), 4)
        val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
        assertEquals(4, timeline.active.single().landing.column)
        assertEquals(5, timeline.active.single().target.position.column)
        timeline.update(.4f)
        assertEquals(4, after.pieces.last().position.column)
        timeline.accept(after, after); assertEquals(1, timeline.startedCount)
        timeline.accept(after, ClientStateReducer.apply(after, state(2, event(2))).state)
        assertEquals(1, timeline.startedCount)
    }
    @Test fun bootstrapReconnectAndOverlappingHistoryDoNotReplay() {
        val old = state(1, event(1)); val after = state(2, event(1) + "," + event(2), 4)
        val timeline = OnlineAbilityTimeline(); timeline.accept(null, old); assertTrue(timeline.active.isEmpty())
        timeline.accept(old, after); assertEquals(1, timeline.startedCount)
        timeline.reset(); timeline.accept(after, state(3, event(3)))
        assertTrue(timeline.active.isEmpty()); assertEquals(1, timeline.startedCount)
    }
    @Test fun swallowKeepsGhostOnlyInVisualState() {
        val before = state(1); val after = state(2, event(1, "SWALLOW"), swallow = true)
        val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
        assertFalse(timeline.active.single().hook); assertEquals(1, after.pieces.size)
        timeline.update(1f); assertTrue(timeline.active.isEmpty()); assertEquals(4, after.pieces.single().storedPieceId)
    }
}
