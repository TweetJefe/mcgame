package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientDraftState
import org.mobachess.match.state.OnlineSquare
import org.mobachess.screen.OnlineDraftSelection

class OnlineDraftSelectionTest {
    private fun state(version: Long, phase: String = "PREPARATION", clock: Long = 15000): ClientDraftState = ClientDraftState.decode("m", version, JsonReader().parse("""
        {"phase":"$phase","step":16,"viewer_side":"WHITE","expected":null,
        "catalog":[{"id":"ZEUS","display_name":"Зевс","role":"ROOK"}],"quotas":{"ROOK":1},"order":[],
        "bans":[],"rosters":{"WHITE":["ZEUS"],"BLACK":["PUDGE"]},"available_heroes":[],
        "assignments":[],"placement_targets":{"ZEUS":[{"row":0,"column":7}],"PUDGE":[{"row":7,"column":0}]},
        "clocks":{"action_ms":0,"reserve_ms":{"WHITE":0,"BLACK":0},"preparation_ms":$clock},"actions":[]}
    """))

    @Test fun clockOnlyUpdateKeepsBusyAndDoesNotInventAConfirmedPlacement() {
        val ui = OnlineDraftSelection()
        val confirmed = state(40)
        ui.accept(confirmed)
        ui.select("ZEUS")
        assertEquals(listOf(OnlineSquare(0, 7)), ui.legalTargets(confirmed))
        ui.submitted(40)
        ui.accept(state(40, clock = 12000))
        assertTrue(ui.pending)
        assertTrue(ui.legalTargets(confirmed).isEmpty())
        assertTrue(confirmed.assignments.isEmpty())
        ui.select("PUDGE")
        assertEquals("ZEUS", ui.heroId)
        ui.accept(state(41))
        assertFalse(ui.pending)
        assertEquals(listOf(OnlineSquare(0, 7)), ui.legalTargets(confirmed))
    }

    @Test fun placementNeverOffersOpponentTargetsAndPhaseChangeClearsSelection() {
        val ui = OnlineDraftSelection()
        val confirmed = state(10)
        ui.accept(confirmed)
        ui.select("PUDGE")
        assertTrue(ui.legalTargets(confirmed).isEmpty())
        ui.select("ZEUS")
        ui.submitted(10)
        ui.rejected()
        assertFalse(ui.pending)
        assertEquals(listOf(OnlineSquare(0, 7)), ui.legalTargets(confirmed))
        ui.accept(state(11, "COMPLETE"))
        assertNull(ui.heroId)
        assertTrue(ui.legalTargets(state(11, "COMPLETE")).isEmpty())
    }
}
