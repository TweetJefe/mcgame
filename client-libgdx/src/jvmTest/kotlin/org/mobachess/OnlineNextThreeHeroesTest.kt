package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.ClientStateReducer
import org.mobachess.match.state.OnlineSquare
import org.mobachess.presentation.animation.OnlineAbilityTimeline

class OnlineNextThreeHeroesTest {
    private fun state(version: Long, ability: String? = null, evolved: Boolean = false, potted: Boolean = false,
                      landed: Boolean = false, hits: String = "", secondCharge: Boolean = false, removedSecond: Boolean = false) = ClientGameState.decode("next", version, JsonReader().parse("""
      {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":3,"move_used":false,
       "pieces":[{"id":3,"side":"WHITE","body":"${if (evolved) "BISHOP" else "PAWN"}","hero_id":"CHRONOMLIN",
         "position":{"row":${if (landed) 3 else 1},"column":1}},
         {"id":7,"side":"BLACK","body":"PAWN","potted":$potted,"position":{"row":4,"column":1}}
         ${if (removedSecond) "" else """,{"id":8,"side":"${if (secondCharge) "BLACK" else "WHITE"}","body":"KNIGHT","position":{"row":0,"column":2}}"""}],
       "events":[${if (ability == null) "" else """{"id":10,"kind":"ABILITY_USED","canonical_kind":"ABILITY_USED","turn_number":3,"actor_id":3,"target_id":7,
         "from_position":{"row":1,"column":1},"to_position":{"row":4,"column":1},"ability_id":"$ability"}$hits"""}],
       "lightning":{"charges":[{"caster_id":3,"target_id":7,"count":2,"expires_after_turn":9}${if (secondCharge) """,{"caster_id":3,"target_id":8,"count":1,"expires_after_turn":9}""" else ""}],
         "pulses":[{"caster_id":3,"target_id":7,"turn":1,"square":{"row":4,"column":1},"kind":"HIT"}]},
       "clock":{"white_ns":$version,"black_ns":100,"running_side":"WHITE"},"outcome":{"finished":false}}
    """))
    private fun hit(id: Int, target: Int, row: Int, column: Int, effect: String) = """,
        {"id":$id,"kind":"MECHANIC_EFFECT","canonical_kind":"MECHANIC_EFFECT","turn_number":3,"actor_id":3,
         "target_id":$target,"to_position":{"row":$row,"column":$column},"effect_type":"$effect"}"""
    @Test fun publicLightningAndPotDecodeWithoutMutatingPriorState() {
        val before = state(1); val after = state(2, potted = true)
        assertFalse(before.pieces[1].potted); assertTrue(after.pieces[1].potted)
        assertEquals(2, after.lightning.charges.single().count)
        assertEquals(9L, after.lightning.charges.single().expiresAfterTurn)
        assertEquals(OnlineSquare(4, 1), after.lightning.pulses.single().square)
        try { (after.lightning.charges as MutableList).clear(); fail("Mutable charges") } catch (_: UnsupportedOperationException) { }
        try { (after.lightning.pulses as MutableList).clear(); fail("Mutable pulses") } catch (_: UnsupportedOperationException) { }
        val clockOnly = ClientStateReducer.apply(after, state(2)).state
        assertTrue(clockOnly.pieces[1].potted); assertEquals(after.lightning, clockOnly.lightning)
    }
    @Test fun serverOrderedHitsDetermineLightningAndYarnRoutesIncludingFriendlySecondary() {
        for ((ability, effect) in listOf("CHAIN_LIGHTNING" to "legacy.lightning_hit", "YARN" to "legacy.yarn_stun")) {
            val before = state(1)
            val after = state(2, ability, hits = hit(11, 7, 4, 1, effect) + hit(12, 8, 0, 2, effect))
            val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
            val playing = timeline.active.single()
            assertEquals(listOf(7, 8), playing.legs.map { it.targetId })
            assertEquals(OnlineSquare(4, 1), playing.legs[1].from)
            assertFalse(playing.animatedPiece)
            timeline.accept(after, after); assertEquals(1, timeline.startedCount)
            timeline.reset(); timeline.accept(null, after); assertTrue(timeline.active.isEmpty())
        }
    }
    @Test fun grappleMovesCasterAndRetainsTargetSquare() {
        val before = state(1); val after = state(2, "GRAPPLE", landed = true)
        val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
        val playing = timeline.active.single()
        assertEquals(3, playing.target.id); assertEquals(OnlineSquare(3, 1), playing.landing)
        assertEquals(OnlineSquare(4, 1), playing.aim); assertTrue(playing.animatedPiece)
        assertEquals(OnlineSquare(1, 1), before.pieces.first().position)
    }
    @Test fun thunderstormStrikesOnlyTheServerSelectedVictimAmongMultipleCharges() {
        for (effect in listOf("legacy.lightning_capture", "legacy.lightning_discharge")) {
            val before = state(1, secondCharge = true)
            val unrelatedCaster = hit(11, 7, 4, 1, effect).replace("\"actor_id\":3", "\"actor_id\":99")
            val nextCast = """,{"id":13,"kind":"ABILITY_USED","canonical_kind":"ABILITY_USED",
                "turn_number":3,"actor_id":3,"ability_id":"UNRELATED"}"""
            val after = state(2, "THUNDERSTORM", secondCharge = true, removedSecond = true,
                hits = unrelatedCaster + hit(12, 8, 0, 2, effect) + nextCast + hit(14, 7, 4, 1, effect))
            assertEquals(2, before.lightning.charges.size)
            assertTrue(after.pieces.any { it.id == 7 }); assertFalse(after.pieces.any { it.id == 8 })
            val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
            val playing = timeline.active.single()
            assertEquals(listOf(OnlineAbilityTimeline.Leg(OnlineSquare(1, 1), OnlineSquare(0, 2), 8)), playing.legs)
            assertFalse(playing.animatedPiece)
            timeline.accept(after, after); assertEquals(1, timeline.startedCount)
        }
        val before = state(1, secondCharge = true)
        val after = state(2, "THUNDERSTORM", secondCharge = true)
        val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
        assertTrue(timeline.active.single().legs.isEmpty())
    }
    @Test fun modelChangesReadAuthoritativeSnapshots() {
        for (ability in listOf("EVOLVE", "CLAY_POT")) {
            val before = state(1); val after = state(2, ability, evolved = true, potted = true)
            val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
            val playing = timeline.active.single()
            when (ability) {
                "EVOLVE" -> { assertEquals("PAWN", playing.target.body); assertEquals("BISHOP", playing.resultingPiece?.body) }
                "CLAY_POT" -> { assertFalse(playing.target.potted); assertTrue(playing.resultingPiece!!.potted) }
            }
            timeline.update(3f); assertTrue(timeline.active.isEmpty())
        }
    }
}
