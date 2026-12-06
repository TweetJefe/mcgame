package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.OnlineGoldIncomeTimeline

class GoldIncomeTest {
    private fun state(version: Long,white: Int=0,black: Int=0,side: String="WHITE",match: String="wallet") =
        ClientGameState.decode(match,version,JsonReader().parse("""
        {"phase":"ACTIVE","viewer_side":"$side","active_side":"WHITE","turn_number":1,"move_used":false,
         "pieces":[],"clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false},
         "economy":{"white_halves":$white,"black_halves":$black}}
        """))
    @Test fun ownGoldIncreaseStartsCoinButSpendingAndEnemyIncomeDoNot() {
        for(side in listOf("WHITE","BLACK")) {
            fun s(v: Long,own: Int,enemy: Int=0) = if(side=="WHITE") state(v,own,enemy,side) else state(v,enemy,own,side)
            val t=OnlineGoldIncomeTimeline();val initial=s(1,10)
            t.accept(null,initial);assertTrue(t.active.isEmpty())
            val increase=s(2,14);t.accept(initial,increase);assertEquals(1,t.active.size)
            t.update(1f);assertTrue(t.active.isEmpty())
            val spent=s(3,8);t.accept(increase,spent);assertTrue(t.active.isEmpty())
            t.accept(spent,s(4,8,20));assertTrue(t.active.isEmpty())
        }
    }
    @Test fun firstSnapshotDuplicatesReconnectAndNewMatchDoNotReplayIncome() {
        val t=OnlineGoldIncomeTimeline();val before=state(1,100);val after=state(2,101)
        t.accept(null,before);assertTrue(t.active.isEmpty())
        t.accept(before,after);assertEquals(1,t.active.size)
        t.accept(before,after);t.accept(after,before);assertEquals(1,t.active.size)
        t.reset();t.accept(after,state(3,120));assertTrue(t.active.isEmpty())
        t.accept(state(3,120),state(1,200,match="new"));assertTrue(t.active.isEmpty())
    }
    @Test fun repeatedGainsHaveBoundedEffectsAndCoinsExpire() {
        val t=OnlineGoldIncomeTimeline();var before=state(1)
        t.accept(null,before)
        for(v in 2L..20L) { val after=state(v,v.toInt());t.accept(before,after);before=after }
        assertEquals(4,t.active.size)
        t.update(-2f);assertEquals(0f,t.active.first().age)
        t.update(1f);assertTrue(t.active.isEmpty())
    }
}
