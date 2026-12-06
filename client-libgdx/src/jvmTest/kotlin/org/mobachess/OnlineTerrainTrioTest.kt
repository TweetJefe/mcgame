package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.ClientStateReducer
import org.mobachess.match.state.OnlineSquare
import org.mobachess.presentation.animation.OnlineAbilityTimeline

class OnlineTerrainTrioTest {
    private fun state(version: Long, events: String = "", terrain: String = "{}", pieces: String = "") =
        ClientGameState.decode("terrain", version, JsonReader().parse("""
        {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":3,"move_used":false,
         "pieces":[$pieces],"events":[$events],"terrain":$terrain,
         "clock":{"white_ns":$version,"black_ns":99},"outcome":{"finished":false}}
        """))
    private val piece = """{"id":3,"side":"WHITE","body":"KNIGHT","hero_id":"FAUN","invisible":true,"silenced":true,"potted":true,"resources_visible":false,"position":{"row":3,"column":3}}"""
    private fun event(id: Int, ability: String? = null, effect: String? = null, target: Int? = null, square: String = "{\"row\":4,\"column\":2}") = """
        {"id":$id,"kind":"${if (ability != null) "ABILITY_USED" else "MECHANIC_EFFECT"}","turn_number":3,"actor_id":3,
         "target_id":${target ?: "null"},"from_position":{"row":3,"column":3},"to_position":$square,
         "ability_id":${ability?.let { "\"$it\"" } ?: "null"},"effect_type":${effect?.let { "\"$it\"" } ?: "null"}}
    """
    private val terrain = """{
      "clouds":[{"caster_id":3,"center":{"row":4,"column":2},"cast_turn":3,"expires_after_turn":7,"cells":[{"row":4,"column":2}]}],
      "mud":[{"caster_id":4,"square":{"row":0,"column":0},"kind":"AMBUSH","expires_after_turn":6}],
      "mines":[{"caster_id":5,"square":{"row":6,"column":5},"planted_turn":2}],
      "blasts":[{"caster_id":3,"turn":3,"landing":{"row":4,"column":2},"corner":{"row":4,"column":2},"size":2,"cells":[{"row":4,"column":2}]}]}
    """
    @Test fun terrainIsImmutableAndClockOnlyUpdatesPreserveTheRecipientProjection() {
        val confirmed = state(2, terrain = terrain, pieces = piece)
        assertTrue(confirmed.pieces.single().invisible && confirmed.pieces.single().silenced && confirmed.pieces.single().potted)
        assertEquals(listOf(OnlineSquare(4, 2)), confirmed.terrain.clouds.single().cells)
        assertFalse(confirmed.pieces.single().resourcesVisible)
        assertEquals("AMBUSH", confirmed.terrain.mud.single().kind)
        assertEquals(2L, confirmed.terrain.mines.single().plantedTurn)
        try { (confirmed.terrain.clouds as MutableList).clear(); fail("Mutable clouds") } catch (_: UnsupportedOperationException) { }
        try { (confirmed.terrain.clouds.single().cells as MutableList).clear(); fail("Mutable footprint") } catch (_: UnsupportedOperationException) { }
        try { (confirmed.terrain.blasts.single().cells as MutableList).clear(); fail("Mutable blast") } catch (_: UnsupportedOperationException) { }
        val same = ClientStateReducer.apply(confirmed, state(2)).state
        assertEquals(confirmed.terrain, same.terrain); assertEquals(confirmed.pieces, same.pieces)
        assertEquals(confirmed, ClientStateReducer.apply(confirmed, state(1)).state)
    }
    @Test fun sixAbilitiesUseOnlyServerCoordinatesAndExactFootprintsEvenWithoutAnActor() {
        for (ability in listOf("CLOUD", "INVISIBILITY", "MUD", "AMBUSH", "PLANT_MINE", "DETONATE")) {
            val before = state(1); val after = state(2, event(10, ability), terrain)
            val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
            val effect = timeline.terrainActive.single()
            assertEquals(ability, effect.ability); assertNull(effect.actor)
            assertEquals(OnlineSquare(3, 3), effect.origin); assertEquals(OnlineSquare(4, 2), effect.destination)
            if (ability in setOf("CLOUD", "DETONATE")) assertEquals(listOf(OnlineSquare(4, 2)), effect.cells)
            timeline.accept(after, after); assertEquals(1, timeline.startedCount)
            timeline.reset(); timeline.accept(null, after); assertFalse(timeline.busy); assertEquals(1, timeline.startedCount)
        }
    }
    @Test fun reactionsUseActualEventVictimsAndNeverNearbyPiecesOrBlastBounds() {
        val before = state(1, pieces = piece)
        val effects = listOf("legacy.mine_trigger", "legacy.bog_capture", "legacy.blast_capture", "legacy.blast_death")
        val after = state(2, effects.mapIndexed { i, type -> event(10 + i, effect = type, target = 99) }.joinToString(","), terrain)
        val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
        assertEquals(4, timeline.terrainActive.size)
        assertTrue(timeline.terrainActive.all { it.event.targetId == 99 && it.destination == OnlineSquare(4, 2) && it.cells.isEmpty() })
        assertEquals(setOf("MINE_TRIGGER", "BOG_CAPTURE", "BLAST_CAPTURE", "BLAST_DEATH"), timeline.terrainActive.map { it.ability }.toSet())
        timeline.update(3f); assertFalse(timeline.busy)
        val empty = state(3, terrain = terrain)
        timeline.accept(after, empty); assertEquals(4, timeline.startedCount)
    }
    @Test fun missingHiddenCoordinatesCannotCreateAnEffectFromTheRemainingModel() {
        val before = state(1, pieces = piece)
        val hidden = """{"id":10,"kind":"MECHANIC_EFFECT","turn_number":3,"actor_id":3,"effect_type":"legacy.bog_capture"}"""
        val after = state(2, hidden)
        val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
        assertFalse(timeline.busy); assertEquals(0, timeline.startedCount)
    }
}
