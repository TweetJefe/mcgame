package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.LightningChargeIndicators

class LightningChargeIndicatorsTest {
    @Test fun localConfirmedChargesProgressFromOneToTwoAndDisappearAfterTheKill() {
        val game = ZeusAnimationFixture.game()
        val id = game.snapshot.pieceAt(ZeusAnimationFixture.targets.first()).id()
        assertTrue(LightningChargeIndicators.local(game.snapshot).isEmpty())
        for (count in 1..2) {
            ZeusAnimationFixture.chain(game)
            val before = game.snapshot
            assertEquals(count, LightningChargeIndicators.local(before).getValue(id).single().count)
            assertEquals(before, game.snapshot)
        }
        ZeusAnimationFixture.chain(game)
        assertTrue(LightningChargeIndicators.local(game.snapshot).isEmpty())
    }

    private fun state(charges: String, viewer: String = "WHITE", casterVisible: Boolean = true): ClientGameState =
        ClientGameState.decode("charge-badges", 3, JsonReader().parse("""
            {"phase":"ACTIVE","viewer_side":"$viewer","active_side":"WHITE","turn_number":3,"move_used":false,
             "pieces":[{"id":10,"side":"BLACK","body":"ROOK","position":{"row":3,"column":3}}
               ${if(casterVisible) ",{\"id\":1,\"side\":\"WHITE\",\"body\":\"ROOK\",\"hero_id\":\"ZEUS\",\"position\":{\"row\":1,\"column\":1}},{\"id\":2,\"side\":\"WHITE\",\"body\":\"BISHOP\",\"hero_id\":\"GINSENG\",\"position\":{\"row\":1,\"column\":2}}" else ""}],
             "lightning":{"charges":[$charges],"pulses":[]},
             "clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}
        """))

    private fun charge(source: Int, count: Int, target: Int = 10) =
        """{"caster_id":$source,"target_id":$target,"count":$count,"expires_after_turn":7}"""

    @Test fun onlineStacksRemainSeparateAndHaveTheSameCountsForBothViewers() {
        for (viewer in listOf("WHITE", "BLACK")) {
            val state = state("${charge(2, 1)},${charge(1, 2)}", viewer)
            val stacks = LightningChargeIndicators.online(state).getValue(10L)
            assertEquals(listOf(1L, 2L), stacks.map { it.casterId })
            assertEquals(listOf(2, 1), stacks.map { it.count })
            assertEquals(listOf("ZEUS", "GINSENG"), stacks.map { it.casterHeroId })
            assertEquals(2, state.lightning.charges.size)
        }
    }

    @Test fun clearedChargesAndUnseenTargetsLeaveNoBadgesAndHiddenSourcesAreNotInvented() {
        assertTrue(LightningChargeIndicators.online(state("")).isEmpty())
        assertTrue(LightningChargeIndicators.online(state(charge(1, 1, 999))).isEmpty())
        val hidden = LightningChargeIndicators.online(state(charge(1, 2), casterVisible = false)).getValue(10L).single()
        assertEquals(2, hidden.count)
        assertNull(hidden.casterHeroId)
    }
}
