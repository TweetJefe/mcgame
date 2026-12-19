package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.*
import org.mobachess.presentation.animation.*

class OnlineLifeTrioTest {
    private fun state(version: Long, events: String = "", life: String = "{}", pieces: String = "") =
        ClientGameState.decode("life", version, JsonReader().parse("""
        {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":3,"move_used":false,
        "pieces":[$pieces],"events":[$events],"life":$life,"clock":{"white_ns":$version,"black_ns":99},"outcome":{"finished":false}}
        """))
    private fun event(id: Int, effect: String, attributes: String = "{}", actor: String = "null", ability: String? = null) = """
        {"id":$id,"kind":"${if (ability == null) "MECHANIC_EFFECT" else "ABILITY_USED"}","turn_number":3,"actor_id":$actor,
        "from_position":{"row":2,"column":2},"to_position":{"row":4,"column":3},"effect_type":"$effect",
        "ability_id":${ability?.let { "\"$it\"" } ?: "null"},"effect_attributes":$attributes}
    """
    @Test fun lifecycleProjectionIsImmutableAndPreservedByClockUpdates() {
        val life = """{"vines":[{"source_id":5,"cast_turn":2,"expires_after_turn":7,"cells":[{"row":4,"column":5}]}],
        "trees":[{"source_id":5,"target_id":7,"cast_turn":4,"expires_after_turn":-1,"square":{"row":5,"column":6}}],
        "yagas":[{"piece_id":10,"source_id":4,"born_turn":1,"expires_after_turn":7,"transformed":false}],
        "eggs":[{"piece_id":3,"hero_id":"PHOENIX","body":"KNIGHT","hatch_after_turn":7}]}"""
        val piece = """{"id":7,"side":"BLACK","body":"PAWN","tree":true,"entangled":true,"protected":true,"resources_visible":false,"position":{"row":5,"column":6}}"""
        val confirmed = state(2, life = life, pieces = piece)
        assertEquals(OnlineSquare(4, 5), confirmed.life.vines.single().cells.single())
        assertEquals(7, confirmed.life.trees.single().targetId)
        assertEquals(7L, confirmed.life.eggs.single().hatchAfterTurn)
        assertTrue(confirmed.pieces.single().let { it.tree && it.entangled && it.protected && !it.resourcesVisible })
        try { (confirmed.life.vines.single().cells as MutableList).clear(); fail("Mutable vine footprint") } catch (_: UnsupportedOperationException) { }
        try { (confirmed.life.eggs as MutableList).clear(); fail("Mutable eggs") } catch (_: UnsupportedOperationException) { }
        assertEquals(confirmed.life, ClientStateReducer.apply(confirmed, state(2)).state.life)
        assertEquals(confirmed, ClientStateReducer.apply(confirmed, state(1)).state)
    }
    @Test fun exactNamespaceAbilitiesAndLifecycleEventsPlayOnceWithoutAnActor() {
        val timeline = OnlineAbilityTimeline(); val before = state(1); timeline.accept(null, before)
        val effects = OnlineLifeEvents.effects.toList()
        val encoded = effects.mapIndexed { i, type -> event(i + 1, type) } +
            OnlineLifeEvents.abilities.mapIndexed { i, ability -> event(i + 1 + effects.size, "unused", ability = ability) }
        val after = state(2, encoded.joinToString(",")); timeline.accept(before, after)
        assertEquals(encoded.size, timeline.startedCount)
        assertTrue(timeline.terrainActive.all { it.actor == null && it.destination == OnlineSquare(4, 3) })
        timeline.accept(after, after); assertEquals(encoded.size, timeline.startedCount)
        timeline.reset(); timeline.accept(after, state(3, encoded.joinToString(",")))
        assertFalse(timeline.busy); assertEquals(encoded.size, timeline.startedCount)
    }
    @Test fun manualYagaTransformationPlaysOneModelChangeOnTheSameSquare() {
        fun piece(hero: String, body: String) = """{"id":10,"side":"WHITE","body":"$body","hero_id":"$hero",
            "position":{"row":4,"column":3}}"""
        val before = state(1, pieces = piece("BABA_YAGA", "PAWN"))
        val events = event(1, "unused", actor = "10", ability = "yaga.transform") + "," +
            event(2, "legacy.yaga_mature", actor = "10")
        val after = state(2, events, pieces = piece("IZBA", "ROOK"))
        val timeline = OnlineAbilityTimeline()
        timeline.accept(null, before)
        timeline.accept(before, after)
        timeline.accept(after, after)
        assertEquals(1, timeline.startedCount)
        val change = timeline.terrainActive.single()
        assertEquals("BABA_YAGA", change.priorActor?.heroId)
        assertEquals("IZBA", change.actor?.heroId)
        assertEquals(OnlineSquare(4, 3), change.destination)
    }

    @Test fun supernovaUsesOnlyExplicitPlacementsIncludingStationaryParticipants() {
        val encoded = event(1, "supernova.shuffle", """{"placements":"3,2,2,4,3;6,4,3,2,2;7,5,6,5,6"}""")
        val placements = OnlineLifeEvents.placements(state(1, encoded).events.single())
        assertEquals(listOf(3, 6, 7), placements.map { it.id })
        assertEquals(OnlineSquare(4, 3), placements[0].to)
        assertEquals(placements[2].from, placements[2].to)
        assertTrue(OnlineLifeEvents.placements(state(1, event(1, "supernova.shuffle")).events.single()).isEmpty())
        try { (placements as MutableList).clear(); fail("Mutable placements") } catch (_: UnsupportedOperationException) { }
    }
    @Test fun expiredVinesUsePreviouslyConfirmedFootprintAndNeverInventVictims() {
        val before = state(1, life = """{"vines":[{"source_id":5,"cast_turn":2,"expires_after_turn":7,"cells":[{"row":4,"column":5},{"row":3,"column":5}]}]}""")
        val timeline = OnlineAbilityTimeline(); timeline.accept(null, before)
        timeline.accept(before, state(2, event(1, "leshy.expired")))
        assertEquals(listOf(OnlineSquare(4, 5), OnlineSquare(3, 5)), timeline.terrainActive.single().cells)
        assertNull(timeline.terrainActive.single().actor)
        timeline.update(3f); assertFalse(timeline.busy)
    }
    @Test fun eggTransitionRetainsBothModelsWithTheSameServerIdentity() {
        fun piece(body: String, hero: String) = """{"id":3,"side":"WHITE","body":"$body","hero_id":"$hero","position":{"row":2,"column":2}}"""
        val before = state(1, pieces = piece("KNIGHT", "PHOENIX"))
        val after = state(2, event(1, "phoenix.egg", actor = "3"), pieces = piece("EGG", "PHOENIX"))
        val timeline = OnlineAbilityTimeline(); timeline.accept(null, before); timeline.accept(before, after)
        val effect = timeline.terrainActive.single()
        assertEquals("KNIGHT", effect.priorActor!!.body)
        assertEquals("EGG", effect.actor!!.body)
        assertEquals(effect.priorActor!!.id, effect.actor!!.id)
        assertEquals("EGG", after.pieces.single().body)
        timeline.update(.8f); assertEquals("EGG", after.pieces.single().body)
    }
    @Test fun passivePhoenixRetainsOnlyTheExplicitServerVictim() {
        val pieces = """{"id":8,"side":"BLACK","body":"PAWN","position":{"row":4,"column":3}},
        {"id":9,"side":"BLACK","body":"PAWN","position":{"row":4,"column":4}}"""
        val before = state(1, pieces = pieces)
        val timeline = OnlineAbilityTimeline(); timeline.accept(null, before)
        timeline.accept(before, state(2, event(1, "phoenix.return", """{"victim":"8"}""")))
        assertEquals(listOf(8), timeline.terrainActive.single().subjects.map { it.id })
        val other = OnlineAbilityTimeline(); other.accept(null, before)
        other.accept(before, state(2, event(1, "phoenix.return")))
        assertTrue(other.terrainActive.single().subjects.isEmpty())
    }
}
