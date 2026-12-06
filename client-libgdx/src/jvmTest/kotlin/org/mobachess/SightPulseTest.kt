package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSquare
import org.mobachess.presentation.animation.OnlineSightPulseTimeline

class SightPulseTest {
    private fun sight(owner: String="WHITE", row: Int=3, col: Int=3, revealed: Boolean=false) =
        """{"owner":"$owner","position":{"row":$row,"column":$col},"expires_on_turn":7,"revealed_by_sight":$revealed}"""
    private fun piece(id: Int, row: Int, col: Int, revealed: Boolean=true) =
        """{"id":$id,"side":"BLACK","body":"PAWN","invisible":true,"revealed_by_sight":$revealed,"position":{"row":$row,"column":$col}}"""
    private fun state(version: Long, sights: List<String> = emptyList(), pieces: List<String> = emptyList(), mine: Boolean=false, match: String="sight") =
        ClientGameState.decode(match,version,JsonReader().parse("""
        {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":false,
         "pieces":[${pieces.joinToString(",")}],"clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false},
         "items":{"sights":[${sights.joinToString(",")}]},
         "terrain":{"mines":[${if(mine) """{"caster_id":9,"square":{"row":5,"column":5},"planted_turn":1,"revealed":true,"revealed_by_sight":true}""" else ""}]}}
        """))

    @Test fun waveRevealsNearThenFarIncludingDiagonalAndFinishes() {
        val before=state(1); val after=state(2,listOf(sight(),sight("BLACK",6,6,true)),listOf(piece(1,3,4),piece(2,6,6)),true)
        val t=OnlineSightPulseTimeline();t.accept(null,before);t.accept(before,after)
        assertEquals(1,t.active.size);assertEquals(0f,t.pieceAlpha(1));assertEquals(0f,t.pieceAlpha(2))
        assertEquals(0f,t.sightAlpha(after.items.sights.last()));assertEquals(0f,t.mineAlpha(after.terrain.mines.single()))
        assertFalse(t.canTargetSquare(OnlineSquare(6,6)))
        t.update(.30f);t.update(.15f)
        assertEquals(1f,t.pieceAlpha(1));assertEquals(0f,t.pieceAlpha(2))
        t.update(.35f);t.update(.15f)
        assertEquals(1f,t.pieceAlpha(2));assertEquals(1f,t.sightAlpha(after.items.sights.last()))
        assertEquals(1f,t.mineAlpha(after.terrain.mines.single()));assertTrue(t.canTargetSquare(OnlineSquare(6,6)))
        t.update(.4f);assertTrue(t.active.isEmpty())
    }
    @Test fun existingVisibilityAndOtherRevealSourcesNeverBlink() {
        val before=state(1,pieces=listOf(piece(1,6,6,false)))
        val after=state(2,listOf(sight()),listOf(piece(1,6,6),piece(2,6,5,false)))
        val t=OnlineSightPulseTimeline();t.accept(null,before);t.accept(before,after)
        assertEquals(1f,t.pieceAlpha(1));assertEquals(1f,t.pieceAlpha(2))
    }
    @Test fun snapshotDuplicatesAndReconnectDoNotReplayPlacement() {
        val before=state(1);val after=state(2,listOf(sight()),listOf(piece(1,6,6)))
        val t=OnlineSightPulseTimeline();t.accept(null,before);t.accept(before,after);t.update(.2f)
        t.accept(before,after);assertEquals(.2f,t.active.single().age)
        t.update(2f);t.accept(after,state(3,listOf(sight()),listOf(piece(1,6,6))))
        assertTrue(t.active.isEmpty())
        t.reset();t.accept(after,after);assertTrue(t.active.isEmpty());assertEquals(1f,t.pieceAlpha(1))
        t.accept(after,state(3,listOf(sight()),match="different"));assertTrue(t.active.isEmpty())
    }
    @Test fun lostSightCancelsWaveWithoutRecreatingHiddenObjects() {
        val before=state(1);val placed=state(2,listOf(sight()),listOf(piece(1,6,6)))
        val t=OnlineSightPulseTimeline();t.accept(null,before);t.accept(before,placed)
        t.accept(placed,state(3));assertTrue(t.active.isEmpty());assertTrue(t.canTargetSquare(OnlineSquare(6,6)))
    }
    @Test fun enemyPlacementDoesNotStartWaveAndAlreadyCoveredArrivalIsImmediate() {
        val t=OnlineSightPulseTimeline();val before=state(1,listOf(sight(col=1)))
        t.accept(null,before)
        val enemy=state(2,listOf(sight(col=1),sight("BLACK",3,4,true)))
        t.accept(before,enemy);assertTrue(t.active.isEmpty())
        val after=state(3,listOf(sight(col=1),sight(col=4)),listOf(piece(1,3,2)))
        t.accept(enemy,after);assertEquals(1f,t.pieceAlpha(1))
    }
    @Test fun anotherRevealSourceReleasesPendingAppearanceImmediately() {
        val before=state(1);val placed=state(2,listOf(sight()),listOf(piece(1,6,6)))
        val t=OnlineSightPulseTimeline();t.accept(null,before);t.accept(before,placed)
        t.accept(placed,state(3,listOf(sight()),listOf(piece(1,6,6,false))))
        assertEquals(1f,t.pieceAlpha(1))
    }
}
