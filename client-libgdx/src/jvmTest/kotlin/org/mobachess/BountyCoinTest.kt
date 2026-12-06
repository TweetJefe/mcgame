package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSquare
import org.mobachess.presentation.animation.*

class BountyCoinTest {
    private fun reward(id: Int=1,bounty: Int=3,kind: String="CAPTURE") =
        """{"id":$id,"turn":1,"kind":"$kind","actor_id":2,"victim_id":4,"bounty_halves":$bounty}"""
    private fun event(id: Int=1,kind: String="MOVE") =
        """{"id":$id,"kind":"$kind","turn_number":1,"actor_id":2,"target_id":4,"from_position":{"row":3,"column":3},"to_position":{"row":5,"column":3}}"""
    private fun state(version: Long,history: List<String> = emptyList(),events: List<String> = emptyList(),after: Boolean=false,actor: Boolean=true,actorRow: Int?=null) =
        ClientGameState.decode("coin",version,JsonReader().parse("""
        {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":$after,
         "pieces":[{"id":3,"side":"WHITE","body":"PAWN","hero_id":"BOUNTY_CROW","position":{"row":1,"column":0}}
         ${if(actor) ","+"""{"id":2,"side":"WHITE","body":"ROOK","position":{"row":${actorRow ?: if(after) 5 else 3},"column":3}}""" else ""}
         ${if(!after) ","+"""{"id":4,"side":"BLACK","body":"KNIGHT","position":{"row":5,"column":3}}""" else ""}],
         "events":[${events.joinToString(",")}],"economy":{"white_halves":${if(after) 9 else 0},"black_halves":0,"history":[${history.joinToString(",")}],"marks":[]},
         "clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}
        """))

    @Test fun bountyCoinWaitsForArrivalAndComesFromKillerRatherThanMarkOwner() {
        val before=state(1);val after=state(2,listOf(reward()),listOf(event()),true)
        val moves=OnlineMoveTimeline();val visuals=OnlineAbilityTimeline();val coins=OnlineBountyCoinTimeline()
        moves.accept(null,before);coins.accept(null,before);moves.accept(before,after);coins.accept(before,after)
        assertEquals(2,coins.active.single().actorId)
        assertEquals(OnlineSquare(5,3),coins.active.single().origin)
        coins.update(.1f,moves,visuals,after);assertFalse(coins.active.single().started)
        assertEquals(0f,coins.active.single().age)
        moves.update(1f);coins.update(.1f,moves,visuals,after)
        assertTrue(coins.active.single().started);assertEquals(1,coins.startedCount)
        assertEquals(9,after.economy.whiteHalves)
        coins.update(1f,moves,visuals,after);assertTrue(coins.active.isEmpty())
    }

    @Test fun noCoinForIncomeTheftPlainCaptureOrMarkApplication() {
        val before=state(1)
        for(after in listOf(
            state(2,listOf(reward(bounty=0)),listOf(event()),true),
            state(2,listOf(reward(kind="INCOME")),emptyList(),true),
            state(2,listOf(reward(kind="STEAL")),emptyList(),true),
            state(2,listOf(reward()),listOf(event(kind="ABILITY_USED")),true),
            state(2,listOf(reward(id=0)),listOf(event()),true)
        )) {
            val coins=OnlineBountyCoinTimeline();coins.accept(null,before);coins.accept(before,after)
            assertTrue(coins.active.isEmpty())
        }
    }

    @Test fun duplicateCaptureEventsAndReconnectNeverReplayReward() {
        val before=state(1)
        val after=state(2,listOf(reward()),listOf(event(),event(2,"CAPTURE")),true)
        val coins=OnlineBountyCoinTimeline();coins.accept(null,before);coins.accept(before,after)
        assertEquals(1,coins.active.size)
        coins.accept(after,after);assertEquals(1,coins.active.size)
        coins.update(2f,OnlineMoveTimeline(),OnlineAbilityTimeline(),after)
        coins.accept(after,state(3,listOf(reward()),listOf(event(),event(2,"CAPTURE")),true))
        assertTrue(coins.active.isEmpty())
        coins.reset();coins.accept(after,state(4,listOf(reward()),listOf(event(3)),true))
        assertTrue(coins.active.isEmpty());assertEquals(1,coins.startedCount)
    }

    @Test fun newlyVisibleOldHistoryDoesNotBecomeARewardForNewUnmarkedCapture() {
        val before=state(5)
        val after=state(6,listOf(reward(10),reward(11,bounty=0)),listOf(event(20)),true)
        val coins=OnlineBountyCoinTimeline();coins.accept(null,before);coins.accept(before,after)
        assertTrue(coins.active.isEmpty())
        val hidden=state(7,listOf(reward(10)),listOf(event(21)),true,actor=false)
        coins.accept(after,hidden);assertTrue(coins.active.isEmpty())
    }

    @Test fun spellCaptureWaitsForItsVisualAndUsesCasterSquare() {
        val before=state(1)
        val spell="""{"id":1,"kind":"ABILITY_USED","turn_number":1,"actor_id":2,"target_id":4,"ability_id":"LASER","from_position":{"row":3,"column":3},"to_position":{"row":5,"column":3}}"""
        val json=state(2,listOf(reward()),listOf(spell,event(2,"LASER_CAPTURE")),true,actorRow=3)
        val visuals=OnlineAbilityTimeline();visuals.accept(null,before);visuals.accept(before,json)
        val coins=OnlineBountyCoinTimeline();coins.accept(null,before);coins.accept(before,json)
        coins.update(.1f,OnlineMoveTimeline(),visuals,json);assertFalse(coins.active.single().started)
        visuals.update(3f);coins.update(.1f,OnlineMoveTimeline(),visuals,json)
        assertTrue(coins.active.single().started)
        assertEquals(OnlineSquare(3,3),coins.active.single().origin)
    }

    @Test fun frameSequenceRisesAndFadesWithoutChangingRewardData() {
        val start=BountyCoinAnimation.pose(0f);val middle=BountyCoinAnimation.pose(.45f);val end=BountyCoinAnimation.pose(BountyCoinAnimation.DURATION)
        assertEquals(0,start.frame);assertEquals(15,end.frame)
        assertEquals(0f,start.opacity);assertEquals(0f,end.opacity)
        assertTrue(middle.rise>start.rise&&end.rise>middle.rise)
        assertTrue(middle.opacity>.9f)
        val history=state(1,listOf(reward())).economy.history
        assertEquals(3,history.single().bountyHalves)
        try { (history as MutableList).clear();fail("Mutable gold history") } catch(_: UnsupportedOperationException) {}
    }
}
