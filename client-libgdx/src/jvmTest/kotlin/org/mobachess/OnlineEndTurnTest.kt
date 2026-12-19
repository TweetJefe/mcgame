package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.OnlineClock
import org.mobachess.match.state.OnlineSide
import org.mobachess.screen.MatchClockReading
import org.mobachess.screen.TurnClockMotion
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.OnlineGameTransport

class OnlineEndTurnTest {
    private class Fixture(sandbox: Boolean = false) : AutoCloseable {
        private lateinit var incoming: (GameServerMessage) -> Unit
        lateinit var failed: (String) -> Unit
        val sent = mutableListOf<String>()
        val session = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, error ->
            incoming = message; failed = error
            object : OnlineGameTransport {
                override fun connect(url: String, onOpen: () -> Unit) = onOpen()
                override fun send(message: String) { sent.add(message) }
                override fun close() {}
                override fun close(finalMessage: String?) {}
            }
        }, sandbox = sandbox)
        private var version = 0L
        init { session.connect(); emit("Authenticated", "{}"); emit("MatchFound", """{"phase":"MATCH"}""") }
        fun emit(type: String, payload: String) {
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"$type","match_id":"end-turn","state_version":${++version},"payload":$payload}"""))
        }
        fun snapshot(moved: Boolean = false, abilityUsed: Boolean = false, active: String = "WHITE",
                     finished: Boolean = false, turn: Int = 1) {
            emit("Snapshot", """{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"$active",
                "turn_number":$turn,"move_used":$moved,"ability_used":$abilityUsed,"pieces":[],"events":[],
                "sandbox":{"enabled":true,"unlimited":true,"catalog":[{"body":"PAWN","title":"Пешка"}]},
                "clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":$finished}}""")
        }
        fun ends() = sent.map { JsonReader().parse(it) }.filter { it.getString("type") == "EndTurn" }
        fun result(id: String, accepted: Boolean) {
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"CommandResult","request_id":"$id",
                "match_id":"end-turn","state_version":$version,"payload":{"accepted":$accepted,"code":"TEST"}}"""))
        }
        override fun close() = session.close()
    }

    @Test fun onlyConfirmedMoveEnablesEndTurnAndNextTurnRequiresAnotherMove() = Fixture().use { f ->
        assertFalse(f.session.canEndTurn()); f.session.endTurn()
        f.snapshot(); assertFalse(f.session.canEndTurn()); f.session.endTurn()
        f.snapshot(abilityUsed = true); assertFalse(f.session.canEndTurn()); f.session.endTurn()
        assertTrue(f.ends().isEmpty())
        // Пустая история допустима: основание доступности — подтверждённый бюджет.
        f.snapshot(moved = true, abilityUsed = true)
        assertTrue(f.session.canEndTurn()); f.session.endTurn()
        assertEquals(1, f.ends().size)
        assertEquals(f.session.state!!.version, f.ends().single().getLong("expected_version"))
        // Повторная очередь того же игрока после автоматического пропуска тоже требует ход.
        f.snapshot(turn = 3); assertFalse(f.session.canEndTurn()); f.session.endTurn()
        assertEquals(1, f.ends().size)
    }

    @Test fun opponentFinishedAndDisconnectedStatesCannotSendEndTurn() = Fixture().use { f ->
        f.snapshot(moved = true, active = "BLACK"); f.session.endTurn()
        assertFalse(f.session.canEndTurn())
        f.snapshot(moved = true, finished = true); f.session.endTurn()
        assertFalse(f.session.canEndTurn())
        f.snapshot(moved = true); assertTrue(f.session.canEndTurn())
        f.failed("Connection lost"); assertFalse(f.session.canEndTurn()); f.session.endTurn()
        assertTrue(f.ends().isEmpty())
    }

    @Test fun sandboxCanAdvanceWithoutMove() = Fixture(sandbox = true).use { f ->
        f.snapshot()
        assertTrue(f.session.canEndTurn()); f.session.endTurn()
        assertEquals(1, f.ends().size)
    }

    @Test fun waitForSnapshotOrMatchingRejectionBeforeRetry() = Fixture().use { f ->
        f.snapshot(moved = true)
        f.session.endTurn()
        f.session.endTurn()
        val first = f.ends().single().getString("request_id")
        f.result("unrelated", false)
        assertTrue(f.session.endingTurn)
        f.result(first, false)
        assertTrue(f.session.canEndTurn())
        f.session.endTurn()
        f.result(f.ends().last().getString("request_id"), true)
        assertFalse(f.session.canEndTurn())
        f.snapshot(active = "BLACK", turn = 2)
        assertFalse(f.session.endingTurn)
        assertFalse(f.session.canEndTurn())
    }

    @Test fun timeRunsOnlyOnServerSelectedDialAndResyncs() {
        val reading = MatchClockReading()
        val clock = OnlineClock(4_000_000_000L, 7_000_000_000L, OnlineSide.WHITE)
        reading.sync(clock, 0)
        reading.sync(clock, 1_000_000_000L)
        assertEquals(2_000_000_000L, reading.nanos(OnlineSide.WHITE, 2_000_000_000L))
        assertEquals(7_000_000_000L, reading.nanos(OnlineSide.BLACK, 2_000_000_000L))
        reading.sync(clock, 3_000_000_000L, live = false)
        assertEquals(1_000_000_000L, reading.nanos(OnlineSide.WHITE, 6_000_000_000L))
        reading.sync(clock.copy(runningSide = null), 6_000_000_000L)
        assertEquals(clock.whiteNs, reading.nanos(OnlineSide.WHITE, 8_000_000_000L))
        reading.sync(clock, 8_000_000_000L)
        assertEquals(0L, reading.nanos(OnlineSide.WHITE, 13_000_000_000L))
    }

    @Test fun plungersWaitForConfirmationAndRecoverAfterRejection() {
        val motion = TurnClockMotion()
        motion.sync(true, false)
        assertEquals(0f, motion.depth(true), .001f)
        motion.press()
        motion.sync(true, true)
        motion.advance(.12f)
        assertEquals(1f, motion.depth(true), .001f)
        assertEquals(1f, motion.depth(false), .001f)
        assertEquals(1f, motion.light(true), .001f)
        motion.sync(true, false)
        motion.advance(.3f)
        assertEquals(0f, motion.depth(true), .001f)
        motion.sync(false, false)
        motion.advance(.1f)
        assertEquals(1f, motion.depth(false), .001f)
        motion.advance(.14f)
        assertTrue(motion.depth(false) < 0f)
        motion.advance(.2f)
        assertEquals(0f, motion.depth(false), .001f)
        assertEquals(1f, motion.light(false), .001f)
        assertEquals(0f, motion.light(true), .001f)
    }
}
