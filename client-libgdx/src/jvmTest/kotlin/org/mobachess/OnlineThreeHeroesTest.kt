package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.OnlineAbilityTimeline

class OnlineThreeHeroesTest {
    private fun state(version: Long, ability: String? = null, actorColumn: Int = 2, targetColumn: Int = 5,
                      target: String = "null", kind: String = "ABILITY_USED", effect: String = "null") = ClientGameState.decode("m", version, JsonReader().parse("""
      {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":3,"move_used":false,"ability_used":false,
       "pieces":[{"id":3,"side":"WHITE","body":"BISHOP","hero_id":"LUMESHARD","position":{"row":2,"column":$actorColumn},
         "blind_turns":2,"stunned_through_turn":9,"starting_color":0,"stunned":true,
         "abilities":[{"id":"STEAL","display_name":"Кража","selection":"NONE","available":true}]},
         {"id":7,"side":"BLACK","body":"PAWN","position":{"row":2,"column":$targetColumn}}],
       "events":[${if (ability == null && effect == "null") "" else """{"id":$version,"kind":"$kind","turn_number":3,"actor_id":3,"target_id":$target,
         "from_position":{"row":2,"column":2},"to_position":{"row":4,"column":2},"ability_id":${ability?.let { "\"$it\"" } ?: "null"},"effect_type":$effect,"canonical_kind":"MECHANIC_EFFECT","effect_attributes":{"source_id":"3","target_id":"7"}}"""}],
       "economy":{"white_halves":6,"black_halves":15,"marks":[{"source_id":3,"target_id":7,"expires_after_turn":12}]},
       "clock":{"white_ns":100,"black_ns":100,"running_side":"WHITE"},"outcome":{"finished":false}}
    """))
    @Test fun publicStatusesMarksAndNoneMetadataAreDecoded() {
        val state = state(1)
        with(state.pieces.first()) {
            assertEquals(2, blindTurns); assertEquals(9L, stunnedThroughTurn); assertEquals(0, startingColor)
            assertTrue(stunned); assertEquals("NONE", abilities.single().selection)
        }
        assertEquals(7, state.economy.marks.single().targetId)
        try { (state.economy.marks as MutableList).clear(); fail("Mutable marks") } catch (_: UnsupportedOperationException) { }
    }
    @Test fun untargetedAbilitiesAndEmptyDestinationsAnimateFromServerFacts() {
        for (ability in listOf("LASER", "TELEPORT", "BOUNTY", "STEAL", "SPEAR")) {
            val before = state(1); val after = state(2, ability, actorColumn = if (ability == "TELEPORT") 4 else 2,
                targetColumn = if (ability == "SPEAR") 6 else 5)
            val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
            val effect = timeline.active.single(); assertEquals(ability, effect.ability)
            assertEquals(ability in setOf("TELEPORT", "SPEAR"), effect.animatedPiece)
            if (ability == "SPEAR") { assertEquals(7, effect.target.id); assertEquals(6, effect.landing.column) }
            if (ability == "TELEPORT") { assertEquals(3, effect.target.id); assertEquals(4, effect.landing.column) }
            timeline.accept(after, after); assertEquals(1, timeline.startedCount)
            timeline.reset(); timeline.accept(after, after); assertTrue(timeline.active.isEmpty()); assertEquals(1, timeline.startedCount)
            assertEquals(5, before.pieces.last().position.column)
        }
    }
    @Test fun canonicalRevengeEffectIsRecognizedIndependentlyOfLegacyKind() {
        val before = state(1); val after = state(2, kind = "MECHANIC_EFFECT", target = "7", effect = "\"legacy.ares_revenge\"")
        val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
        assertEquals("ARES_REVENGE", timeline.active.single().ability)
        assertFalse(timeline.active.single().animatedPiece)
        assertEquals("MECHANIC_EFFECT", after.events.single().canonicalKind)
        assertEquals(mapOf("source_id" to "3", "target_id" to "7"), after.events.single().effectAttributes)
        try { (after.events.single().effectAttributes as MutableMap).clear(); fail("Mutable event attributes") } catch (_: UnsupportedOperationException) { }
        timeline.accept(after, after); assertEquals(1, timeline.startedCount)
        timeline.reset(); timeline.accept(after, after); assertTrue(timeline.active.isEmpty())
    }
}
