package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import model.Position
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.*
import org.mobachess.presentation.animation.*
import org.mobachess.render.BoardGeometry

class BolotnikVolleyTest {
    private fun piece(id: Int,row: Int,column: Int) = """{"id":$id,"side":"WHITE","body":"KNIGHT","position":{"row":$row,"column":$column}}"""
    private fun state(version: Long, events: String, pieces: String) = ClientGameState.decode("volley",version,JsonReader().parse("""
        {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":3,"move_used":false,
        "pieces":[$pieces],"events":[$events],"clock":{"white_ns":99,"black_ns":99},"outcome":{"finished":false}}
    """))
    private val cast = """{"id":10,"kind":"ABILITY_USED","turn_number":3,"actor_id":3,"ability_id":"AMBUSH","from_position":{"row":3,"column":3}}"""
    private val marker = """{"id":11,"kind":"MECHANIC_EFFECT","turn_number":3,"actor_id":3,"effect_type":"bolotnik.volley","effect_attributes":{"origin":"3,3","destinations":"5,2;1,4;4,5","volley_sequence":"8"}}"""
    private fun hit(id: Int,index: Int,row: Int,column: Int,victim: Int,sequence: Int=8) = """{"id":$id,"kind":"MECHANIC_EFFECT","turn_number":3,"actor_id":3,"target_id":$victim,"to_position":{"row":$row,"column":$column},"effect_type":"legacy.bog_capture","effect_attributes":{"launch_index":"$index","volley_sequence":"$sequence"}}"""
    @Test fun serverOrderSurvivesEmptyFinalTerrainAndSequentialActorPoses() {
        val before=state(1,"",listOf(piece(3,3,3),piece(4,5,2),piece(5,4,5)).joinToString(","))
        val after=state(2,listOf(cast,marker,hit(12,2,4,5,5),hit(13,0,5,2,4)).joinToString(","),piece(3,4,5))
        val timeline=OnlineAbilityTimeline(); timeline.accept(null,before); timeline.accept(before,after)
        val effect=timeline.terrainActive.single(); val volley=effect.volley!!
        assertEquals(listOf(OnlineSquare(5,2),OnlineSquare(1,4),OnlineSquare(4,5)),volley.destinations)
        assertEquals(listOf(0,2),volley.hits.map { it.index })
        assertEquals(listOf(4,5),volley.hits.map { it.victim!!.id })
        for(flipped in listOf(false,true)) {
            val geometry=BoardGeometry().apply { this.flipped=flipped }
            assertEquals(geometry.anchor(Position(3,3)),volley.pose(1.19f,geometry).anchor)
            assertEquals(geometry.anchor(Position(5,2)),volley.pose(1.5f,geometry).anchor)
            assertEquals(geometry.anchor(Position(5,2)),volley.pose(2.39f,geometry).anchor)
            assertEquals(geometry.anchor(Position(4,5)),volley.pose(2.7f,geometry).anchor)
            val mid=volley.pose(1.34f,geometry)
            assertTrue(mid.anchor.y>mid.ground.y)
        }
        assertEquals(OnlineSquare(4,5),after.pieces.single().position)
        timeline.accept(after,after); assertEquals(1,timeline.startedCount)
        timeline.update(3f); assertFalse(timeline.busy)
        timeline.reset(); timeline.accept(null,after); assertFalse(timeline.busy)
    }
    @Test fun aCounterCaptureStopsTheActorAtTheAssociatedLanding() {
        val before=state(1,"",listOf(piece(3,3,3),piece(4,5,2)).joinToString(","))
        val death="""{"id":13,"kind":"ARES_REVENGE","turn_number":3,"actor_id":4,"target_id":3,"effect_type":"legacy.ares_revenge","canonical_kind":"MECHANIC_EFFECT"}"""
        val after=state(2,listOf(cast,marker,hit(12,0,5,2,4),death).joinToString(","),"")
        val volley=BolotnikVolley.read(after.events[1],before,after)!!
        assertEquals(0,volley.deathIndex)
        assertEquals(3,volley.destinations.size)
        val timeline=OnlineAbilityTimeline(); timeline.accept(null,before); timeline.accept(before,after)
        val reaction=timeline.active.single()
        assertEquals("ARES_REVENGE",reaction.ability)
        assertFalse(reaction.animatedPiece)
        assertEquals(-BolotnikArt.landing(0),reaction.age,0f)
        timeline.update(1.19f); assertTrue(reaction.age<0f)
        timeline.update(.02f); assertTrue(reaction.age>=0f)
    }
    @Test fun aDifferentVolleySequenceDoesNotAddAVisualCaptureOrApplyClientRangeRules() {
        val before=state(1,"",piece(3,3,3))
        val distant=marker.replace("5,2;1,4;4,5","0,7;7,0;7,7")
        val after=state(2,listOf(cast,distant,hit(12,0,5,2,4,9)).joinToString(","),piece(3,3,3))
        val volley=BolotnikVolley.read(after.events[1],before,after)!!
        assertTrue(volley.hits.isEmpty())
        assertEquals(OnlineSquare(0,7),volley.destinations.first())
        val fresh=OnlineAbilityTimeline(); fresh.accept(null,after)
        assertFalse(fresh.busy)
    }
    @Test fun timingStaggersAtHalfFlightAndMalformedCoordinatesAreIgnored() {
        assertEquals(BolotnikArt.FLIGHT/2,BolotnikArt.launch(1),0f)
        assertEquals(BolotnikArt.landing(0),BolotnikArt.launch(2),0f)
        assertNull(BolotnikArt.square("9,1")); assertNull(BolotnikArt.square("1"))
        assertNull(BolotnikArt.square("a,2"))
    }
}
