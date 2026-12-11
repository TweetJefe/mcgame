package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.OnlinePieceAppearance

class OnlineIllusionAppearanceTest {
    private fun state(owner: String, viewer: String, active: String = owner, sourceHero: String = "CLOWNGANGER",
                      record: Boolean = true, flag: Boolean = true, model: String = "ILLUSION"): ClientGameState {
        val origin = if (record) """{"piece_id":33,"source_id":1,"born_at":{"row":3,"column":3},
            "born_turn":1,"expires_after_turn":7,"extended":false}""" else ""
        return ClientGameState.decode("clown-appearance", 2, JsonReader().parse("""
            {"phase":"ACTIVE","viewer_side":"$viewer","active_side":"$active","turn_number":2,"move_used":false,
             "pieces":[
                {"id":1,"side":"$owner","body":"KNIGHT","hero_id":"$sourceHero","position":{"row":3,"column":3}},
                {"id":33,"side":"$owner","body":"KNIGHT","hero_id":"$model","is_illusion":$flag,
                 "position":{"row":4,"column":5}}],
             "final":{"illusions":[$origin]},"clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}
        """))
    }

    @Test fun eitherOwnerSeesTheDistinctCopyOnBothPlayersTurnsWithoutChangingTheSnapshot() {
        for (owner in listOf("WHITE", "BLACK")) for (active in listOf("WHITE", "BLACK")) {
            val state = state(owner, owner, active)
            val copy = state.pieces.single { it.id == 33 }
            val original = state.pieces.single { it.id == 1 }
            val displayed = OnlinePieceAppearance.displayed(state, copy)
            assertEquals("ILLUSION", displayed.heroId)
            assertEquals(copy.position, displayed.position)
            assertEquals(copy.side, displayed.side)
            assertSame(original, OnlinePieceAppearance.displayed(state, original))
            assertSame(copy, state.pieces.single { it.id == 33 })
            assertEquals(displayed, OnlinePieceAppearance.displayed(state, displayed))
        }
    }

    @Test fun anOwnerFlagOrAnOwnOriginRecordIsEnoughToSelectTheCopyModel() {
        val flagged = state("WHITE", "WHITE", record = false, model = "CLOWNGANGER")
        assertEquals("ILLUSION", OnlinePieceAppearance.displayed(flagged, flagged.pieces.last()).heroId)
        val recorded = state("BLACK", "BLACK", flag = false, model = "CLOWNGANGER")
        assertEquals("ILLUSION", OnlinePieceAppearance.displayed(recorded, recorded.pieces.last()).heroId)
    }

    @Test fun opponentKeepsTheOriginalAppearanceInCurrentAndLegacyViews() {
        for (owner in listOf("WHITE", "BLACK")) {
            val viewer = if (owner == "WHITE") "BLACK" else "WHITE"
            val legacy = state(owner, viewer)
            assertEquals("CLOWNGANGER", OnlinePieceAppearance.displayed(legacy, legacy.pieces.last()).heroId)
            val filtered = state(owner, viewer, record = false, flag = false, model = "CLOWNGANGER")
            assertSame(filtered.pieces.last(), OnlinePieceAppearance.displayed(filtered, filtered.pieces.last()))
        }
    }

    @Test fun aBorrowedCopyAlsoLooksDistinctToItsOwnerAndLikeItsSourceToTheOpponent() {
        val own = state("WHITE", "WHITE", sourceHero = "GINSENG")
        assertEquals("ILLUSION", OnlinePieceAppearance.displayed(own, own.pieces.last()).heroId)
        val enemy = state("WHITE", "BLACK", sourceHero = "GINSENG")
        assertEquals("GINSENG", OnlinePieceAppearance.displayed(enemy, enemy.pieces.last()).heroId)
    }
}
