package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import model.Position
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSquare
import org.mobachess.presentation.animation.OnlineMoveTimeline
import org.mobachess.render.BoardGeometry

class OnlineMoveTest {
    private fun piece(id: Int,row: Int,column: Int,side: String="WHITE",body: String="PAWN") =
        """{"id":$id,"side":"$side","body":"$body","position":{"row":$row,"column":$column}}"""
    private fun move(id: Int,actor: Int,fr: Int,fc: Int,tr: Int,tc: Int,target: Int?=null) =
        """{"id":$id,"kind":"MOVE","turn_number":1,"actor_id":$actor,"target_id":$target,"from_position":{"row":$fr,"column":$fc},"to_position":{"row":$tr,"column":$tc}}"""
    private fun state(version: Long,pieces: List<String>,events: List<String> = emptyList(), final: String = "{}") =
        ClientGameState.decode("moves",version,JsonReader().parse("""
        {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":false,
         "pieces":[${pieces.joinToString(",")}],"events":[${events.joinToString(",")}],
         "final":$final,"clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}
        """))

    @Test fun ownAndOpponentMovesSlideOnlyAfterConfirmationWithoutMutatingSnapshots() {
        val before=state(1,listOf(piece(1,1,2),piece(2,6,5,"BLACK")))
        val after=state(2,listOf(piece(1,3,2),piece(2,6,5,"BLACK")),listOf(move(1,1,1,2,3,2)))
        val timeline=OnlineMoveTimeline();timeline.accept(null,before)
        assertTrue(timeline.active.isEmpty());timeline.accept(before,after)
        val playing=timeline.active.single();val geometry=BoardGeometry()
        assertEquals(geometry.anchor(Position(1,2)),playing.slide.pose(0f,geometry).anchor)
        timeline.update(.225f)
        val mid=playing.slide.pose(playing.age,geometry).anchor
        assertTrue(mid.y>geometry.anchor(Position(1,2)).y&&mid.y<geometry.anchor(Position(3,2)).y)
        assertEquals(OnlineSquare(3,2),after.pieces.first().position)
        timeline.update(.3f);assertTrue(timeline.active.isEmpty())
        val black=state(3,listOf(piece(1,3,2),piece(2,4,5,"BLACK")),listOf(move(1,1,1,2,3,2),move(2,2,6,5,4,5)))
        timeline.accept(after,black);assertEquals(2,timeline.active.single().piece.id)
        assertEquals(2,timeline.startedCount)
        geometry.flipped=true
        assertEquals(geometry.anchor(Position(6,5)),timeline.active.single().slide.pose(0f,geometry).anchor)
    }

    @Test fun duplicateClockSnapshotsAndReconnectDoNotReplayMoves() {
        val before=state(1,listOf(piece(1,1,2)))
        val after=state(2,listOf(piece(1,2,2)),listOf(move(1,1,1,2,2,2)))
        val timeline=OnlineMoveTimeline();timeline.accept(null,before);timeline.accept(before,after)
        timeline.accept(after,after);assertEquals(1,timeline.startedCount)
        timeline.update(1f);timeline.accept(after,state(3,listOf(piece(1,2,2)),listOf(move(1,1,1,2,2,2))))
        assertTrue(timeline.active.isEmpty())
        timeline.reset();timeline.accept(after,state(4,listOf(piece(1,2,2)),listOf(move(2,1,1,2,2,2))))
        assertTrue(timeline.active.isEmpty());assertEquals(1,timeline.startedCount)
    }

    @Test fun successiveMovesOfSamePieceAreContinuousAndQueued() {
        val a=state(1,listOf(piece(1,1,2)))
        val b=state(2,listOf(piece(1,2,2)),listOf(move(1,1,1,2,2,2)))
        val c=state(3,listOf(piece(1,3,2)),listOf(move(1,1,1,2,2,2),move(2,1,2,2,3,2)))
        val timeline=OnlineMoveTimeline();timeline.accept(null,a);timeline.accept(a,b);timeline.update(.2f)
        val first=timeline.active.single();timeline.accept(b,c)
        assertSame(first,timeline.active.single());timeline.update(.26f)
        assertEquals(OnlineSquare(2,2),timeline.active.single().from)
        assertEquals(OnlineSquare(3,2),timeline.active.single().to)
        timeline.update(1f);assertTrue(timeline.active.isEmpty())
    }

    @Test fun castlingAnimatesBothConfirmedKingAndRook() {
        val before=state(1,listOf(piece(1,0,4,body="KING"),piece(2,0,7,body="ROOK")))
        val after=state(2,listOf(piece(1,0,6,body="KING"),piece(2,0,5,body="ROOK")),listOf(move(1,1,0,4,0,6)))
        val timeline=OnlineMoveTimeline();timeline.accept(null,before);timeline.accept(before,after)
        assertEquals(setOf(1,2),timeline.active.map { it.piece.id }.toSet())
        assertEquals(OnlineSquare(0,5),timeline.active.first { it.piece.id==2 }.to)
    }

    @Test fun promotionArrivesAsPawnAndThenUsesConfirmedQueen() {
        val before=state(1,listOf(piece(1,6,2)))
        val after=state(2,listOf(piece(1,7,2,body="QUEEN")),listOf(move(1,1,6,2,7,2)))
        val timeline=OnlineMoveTimeline();timeline.accept(null,before);timeline.accept(before,after)
        assertEquals("PAWN",timeline.active.single().piece.body)
        assertEquals("QUEEN",after.pieces.single().body)
        timeline.update(1f);assertFalse(timeline.busy)
    }

    @Test fun capturesAndEnPassantKeepVisibleVictimUntilArrival() {
        for(victimRow in listOf(5,4)) {
            val before=state(1,listOf(piece(1,4,2),piece(2,victimRow,3,"BLACK")))
            val after=state(2,listOf(piece(1,5,3)),listOf(move(1,1,4,2,5,3,2)))
            val timeline=OnlineMoveTimeline();timeline.accept(null,before);timeline.accept(before,after)
            assertEquals(OnlineSquare(victimRow,3),timeline.active.single().victims.single().position)
            assertEquals(1,after.pieces.size);timeline.update(1f);assertTrue(timeline.active.isEmpty())
        }
    }

    @Test fun hiddenOriginsAndNewlyRevealedActorsAreNeverReconstructed() {
        val before=state(1,listOf(piece(1,1,2)))
        val after=state(2,listOf(piece(1,2,2)),listOf(move(1,1,1,2,2,2).replace("\"from_position\":{\"row\":1,\"column\":2}","\"from_position\":null")))
        val timeline=OnlineMoveTimeline();timeline.accept(null,before);timeline.accept(before,after)
        assertTrue(timeline.active.isEmpty())
        val hidden=state(1,emptyList());val revealed=state(2,listOf(piece(1,2,2)),listOf(move(1,1,1,2,2,2)))
        val another=OnlineMoveTimeline();another.accept(null,hidden);another.accept(hidden,revealed)
        assertTrue(another.active.isEmpty())
    }

    @Test fun becomingHiddenCancelsOldMotionAndDoesNotAnimateAnAbsentActor() {
        val a=state(1,listOf(piece(1,1,2)))
        val b=state(2,listOf(piece(1,2,2)),listOf(move(1,1,1,2,2,2)))
        val c=state(3,emptyList(),listOf(move(2,1,2,2,3,2)))
        val timeline=OnlineMoveTimeline();timeline.accept(null,a);timeline.accept(a,b);timeline.accept(b,c)
        assertTrue(timeline.active.isEmpty())
    }

    @Test fun abilityDisplacementKeepsItsOwnAnimationAndCancelsStaleOrdinaryMove() {
        val a=state(1,listOf(piece(1,1,2)))
        val b=state(2,listOf(piece(1,2,2)),listOf(move(1,1,1,2,2,2)))
        val c=state(3,listOf(piece(1,5,5)),listOf("""{"id":2,"kind":"ABILITY_USED","turn_number":1,"actor_id":1,"ability_id":"TELEPORT","from_position":{"row":2,"column":2},"to_position":{"row":5,"column":5}}"""))
        val timeline=OnlineMoveTimeline();timeline.accept(null,a);timeline.accept(a,b);timeline.accept(b,c)
        assertTrue(timeline.active.isEmpty());assertEquals(1,timeline.startedCount)
    }

    @Test fun illusionKeepsItsExistingPublicAppearanceWhileMoving() {
        val source=piece(1,1,1,body="BISHOP").dropLast(1)+",\"hero_id\":\"GINSENG\"}"
        val clone=piece(3,2,2,body="BISHOP").dropLast(1)+",\"hero_id\":\"ILLUSION\"}"
        val moved=piece(3,3,3,body="BISHOP").dropLast(1)+",\"hero_id\":\"ILLUSION\"}"
        val illusion="""{"illusions":[{"piece_id":3,"source_id":1,"born_at":{"row":2,"column":2},"born_turn":1,"expires_after_turn":5,"extended":false}]}"""
        val before=state(1,listOf(source,clone),final=illusion)
        val after=state(2,listOf(source,moved),listOf(move(1,3,2,2,3,3)),illusion)
        val timeline=OnlineMoveTimeline();timeline.accept(null,before);timeline.accept(before,after)
        assertEquals(3,timeline.active.single().piece.id)
        assertEquals("GINSENG",timeline.active.single().piece.heroId)
    }

    @Test fun attackerKilledByConfirmedCounterCaptureStillTravelsToItsCaptureSquare() {
        val before=state(1,listOf(piece(1,4,2),piece(2,5,3,"BLACK",body="BISHOP")))
        val death="""{"id":2,"kind":"COUNTER_CAPTURE","turn_number":1,"actor_id":2,"target_id":1,"to_position":{"row":5,"column":3}}"""
        val after=state(2,emptyList(),listOf(move(1,1,4,2,5,3,2),death))
        val timeline=OnlineMoveTimeline();timeline.accept(null,before);timeline.accept(before,after)
        assertEquals(1,timeline.active.single().piece.id)
        assertEquals(OnlineSquare(5,3),timeline.active.single().to)
        timeline.update(1f);assertTrue(timeline.active.isEmpty())
    }
}
