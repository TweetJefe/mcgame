package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.ClientStateReducer
import org.mobachess.transport.game.GameProtocol

class OnlineStateTest {
    private fun state(version: Long, row: Int = 1, whiteNs: Long = 100) = ClientGameState.decode("match", version, JsonReader().parse("""
        {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":false,
        "pieces":[{"id":1,"side":"WHITE","body":"PAWN","position":{"row":$row,"column":0}}],
        "clock":{"white_ns":$whiteNs,"black_ns":100,"running_side":"WHITE"},
        "outcome":{"finished":false,"winner":null,"reason":null}}
    """))
    @Test fun oldSnapshotsCannotRollBackBoardOrClock() {
        val current = state(4, 2, 50)
        val update = ClientStateReducer.apply(current, state(3))
        assertSame(current, update.state); assertFalse(update.boardChanged)
    }
    @Test fun duplicateVersionUpdatesClockWithoutReplayingBoard() {
        val current = state(4, 2)
        val update = ClientStateReducer.apply(current, state(4, 1, 25))
        assertEquals(2, update.state.pieces.single().position.row)
        assertEquals(25L, update.state.clock.whiteNs); assertFalse(update.boardChanged)
    }
    @Test fun nextConfirmedVersionChangesBoardAndPreservesPreviousSnapshot() {
        val current = state(1)
        val update = ClientStateReducer.apply(current, state(2, 2))
        assertTrue(update.boardChanged); assertEquals(1, current.pieces.single().position.row)
        assertEquals(2, update.state.pieces.single().position.row)
    }
    @Test fun pieceCollectionCannotBeMutated() {
        val snapshot = state(1)
        try { (snapshot.pieces as MutableList).clear(); fail("Mutable confirmed snapshot") }
        catch (_: UnsupportedOperationException) { }
    }
    @Test fun protocolProducesEnvelopeAndEscapesPayload() {
        val command = JsonReader().parse(GameProtocol.encode("Authenticate", "request", payload = mapOf("ticket" to "a\"b")))
        assertEquals(1, command.getInt("protocol_version")); assertEquals("a\"b", command.get("payload").getString("ticket"))
        val move = JsonReader().parse(GameProtocol.encode("MovePiece", "request", "match", 3, mapOf("piece_id" to 1, "destination" to mapOf("row" to 2, "column" to 0))))
        assertEquals(3L, move.getLong("expected_version")); assertEquals(2, move.get("payload").get("destination").getInt("row"))
    }
    @Test(expected = IllegalArgumentException::class) fun incompatibleProtocolRejected() {
        GameProtocol.decode("""{"protocol_version":2,"type":"Snapshot","payload":{}}""")
    }
    @Test fun reconnectBackoffIsBoundedAndResetAfterAdmission() {
        val policy = org.mobachess.session.online.OnlineRetryPolicy()
        assertEquals(listOf(1L, 2L, 4L, 8L, 8L, null), (1..6).map { policy.nextDelay("Connection reset") })
        policy.reset(); assertEquals(1L, policy.nextDelay("Connection reset"))
    }
    @Test fun reconnectNeverRetriesAdmissionReplacementOrProtocolFailure() {
        for (error in listOf("Connection closed (4400): protocol", "Connection closed (4401): admission", "Connection closed (4409): replaced", "Invalid server message: version", "ProtocolError")) {
            assertEquals(null, org.mobachess.session.online.OnlineRetryPolicy().nextDelay(error))
        }
    }
}
