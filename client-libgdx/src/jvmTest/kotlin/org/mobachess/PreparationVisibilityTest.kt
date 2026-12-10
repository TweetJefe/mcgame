package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.match.state.ClientDraftReducer
import org.mobachess.match.state.ClientDraftState
import org.mobachess.match.state.OnlineSide

class PreparationVisibilityTest {
    private fun snapshot(viewer: OnlineSide, phase: String, version: Long = 1): ClientDraftState =
        ClientDraftState.decode("private-preparation", version, JsonReader().parse("""
            {"phase":"$phase","step":16,"viewer_side":"${viewer.name}","expected":null,
             "catalog":[],"quotas":{},"order":[],"bans":[],
             "rosters":{"WHITE":["ZEUS"],"BLACK":["PUDGE"]},"available_heroes":[],
             "assignments":[
                {"hero_id":"ZEUS","side":"WHITE","square":{"row":0,"column":0}},
                {"hero_id":"PUDGE","side":"BLACK","square":{"row":7,"column":7}}],
             "placement_targets":{},"clocks":{"action_ms":0,
                "reserve_ms":{"WHITE":0,"BLACK":0},"preparation_ms":15000},"actions":[]}
        """))

    @Test fun preparationRetainsOnlyOwnPositionsEvenWhenAnOlderServerSendsBothSides() {
        for (viewer in OnlineSide.entries) {
            val state = snapshot(viewer, "PREPARATION")
            assertEquals(1, state.assignments.size)
            assertEquals(viewer, state.assignments.single().side)
            assertEquals(listOf("ZEUS"), state.rosters[OnlineSide.WHITE])
            assertEquals(listOf("PUDGE"), state.rosters[OnlineSide.BLACK])
        }
    }

    @Test fun completedDraftRevealsBothLineupsForEitherPlayer() {
        for (viewer in OnlineSide.entries) {
            assertEquals(setOf(OnlineSide.WHITE, OnlineSide.BLACK),
                snapshot(viewer, "COMPLETE").assignments.map { it.side }.toSet())
        }
    }

    @Test fun reconnectAndClockUpdatesKeepPreparationPrivateUntilAConfirmedCompletion() {
        for (viewer in OnlineSide.entries) {
            var state = snapshot(viewer, "PREPARATION", 10)
            state = ClientDraftReducer.apply(state, snapshot(viewer, "PREPARATION", 10))
            state = ClientDraftReducer.apply(state, snapshot(viewer, "PREPARATION", 11))
            assertTrue(state.assignments.all { it.side == viewer })
            state = ClientDraftReducer.apply(state, snapshot(viewer, "COMPLETE", 12))
            assertEquals(2, state.assignments.size)
        }
    }
}
