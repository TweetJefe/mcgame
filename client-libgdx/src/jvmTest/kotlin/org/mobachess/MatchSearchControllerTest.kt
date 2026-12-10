package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.session.online.MatchSearchController
import org.mobachess.session.online.MatchSearchPhase
import org.mobachess.session.online.OnlineConnectionPhase
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.session.online.OnlineRetryScheduler
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.OnlineGameTransport
import org.mobachess.transport.platform.GameAdmission
import org.mobachess.transport.platform.PlatformFailure
import java.util.concurrent.CompletableFuture

/** Настоящая клиентская сессия; подменены только часы, транспорт и планировщик сети. */
class MatchSearchControllerTest {
    class Wire(val incoming: (GameServerMessage) -> Unit, val failure: (String) -> Unit) : OnlineGameTransport {
        val commands = mutableListOf<String>()
        var closed = false
        override fun connect(url: String, onOpen: () -> Unit) = onOpen()
        override fun send(message: String) { commands.add(JsonReader().parse(message).getString("type")) }
        override fun close() { closed = true }
        override fun close(finalMessage: String?) { finalMessage?.let(::send); close() }
        fun emit(type: String, payload: String = "{}", match: String? = null, version: Long? = null) {
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"$type","match_id":${match?.let { "\"$it\"" } ?: "null"},"state_version":${version ?: "null"},"payload":$payload}"""))
        }
    }
    class Retry : OnlineRetryScheduler {
        var pending: (() -> Unit)? = null
        override fun schedule(delaySeconds: Long, action: () -> Unit): AutoCloseable {
            pending = action
            return AutoCloseable { pending = null }
        }
    }
    private class Harness : AutoCloseable {
        var now = 0L
        val wires = mutableListOf<Wire>()
        val retries = mutableListOf<Retry>()
        val sessions = mutableListOf<OnlineGameSession>()
        val search = MatchSearchController(createSession = {
            val retry = Retry().also(retries::add)
            OnlineGameSession("wss://fake", "ticket", { it() }, retry,
                createTransport = { message, error -> Wire(message, error).also(wires::add) }).also(sessions::add)
        }, nanoTime = { now })
        val wire get() = wires.last()
        override fun close() { search.close(); sessions.forEach { it.close() } }
    }

    @Test fun startIsIdempotentAndElapsedIsTimeSpentRatherThanAnEstimate() = Harness().use { h ->
        h.search.start(); h.search.start()
        assertEquals(1, h.sessions.size)
        assertEquals(MatchSearchPhase.CONNECTING, h.search.state.phase)
        h.now = 12_500_000_000L
        assertEquals("0:12", h.search.state.elapsed)
        h.wire.emit("Authenticated")
        h.search.start()
        assertEquals(MatchSearchPhase.SEARCHING, h.search.state.phase)
        assertEquals(listOf("Authenticate", "QueueJoin"), h.wire.commands)
        h.now = 75_000_000_000L
        assertEquals("1:15", h.search.state.elapsed)
    }

    @Test fun cancelSendsQueueLeaveAndRejectsLateMatchFoundBeforeRestart() = Harness().use { h ->
        h.search.start(); h.wire.emit("Authenticated")
        val old = h.wire
        assertTrue(h.search.cancel())
        assertEquals("QueueLeave", old.commands.last()); assertTrue(old.closed)
        old.emit("MatchFound", """{"phase":"DRAFT"}""", "late")
        assertNull(h.search.takeFoundSession())
        assertEquals(MatchSearchPhase.IDLE, h.search.state.phase)
        h.search.start(); h.wire.emit("Authenticated")
        assertEquals(2, h.sessions.size)
        assertEquals(1, h.wire.commands.count { it == "QueueJoin" })
    }

    @Test fun cancelledAdmissionAndRetryCannotReopenTheOldQueue() {
        val ticket = CompletableFuture<GameAdmission>()
        var created = 0
        val search = MatchSearchController(createSession = {
            OnlineGameSession("", "", { it() }, createTransport = { message, error ->
                created++; Wire(message, error)
            }, ticketSupplier = { ticket })
        })
        search.start(); search.cancel()
        ticket.complete(GameAdmission("late", "later", "wss://fake", "player"))
        assertEquals(0, created); assertNull(search.takeFoundSession())
        Harness().use { h ->
            h.search.start(); h.wire.failure("Connection closed (1006)")
            assertEquals(MatchSearchPhase.RETRYING, h.search.state.phase)
            val lateRetry = h.retries.last().pending!!
            h.search.close(); lateRetry()
            assertEquals(1, h.wires.size)
        }
    }

    @Test fun transientConnectionLossKeepsOneOwnerAndTheSameElapsedTimer() = Harness().use { h ->
        h.search.start(); h.wire.emit("Authenticated")
        h.now = 9_000_000_000L
        h.wire.failure("Connection closed (1006)")
        assertEquals(MatchSearchPhase.RETRYING, h.search.state.phase)
        h.retries.last().pending!!.invoke()
        h.wire.emit("Authenticated")
        assertEquals(1, h.sessions.size); assertEquals(2, h.wires.size)
        assertEquals("0:09", h.search.state.elapsed)
        assertEquals(MatchSearchPhase.SEARCHING, h.search.state.phase)
    }

    @Test fun terminalAdmissionFailuresBecomeRetryableUiErrorsWithoutFallbackTransport() {
        for (code in listOf(401, 403, 404, 409)) {
            var transports = 0
            var attempts = 0
            MatchSearchController(createSession = {
                attempts++
                OnlineGameSession("", "", { it() }, createTransport = { message, error ->
                    transports++; Wire(message, error)
                }, ticketSupplier = { CompletableFuture.failedFuture(PlatformFailure(code, "Отказ")) })
            }).use { search ->
                search.start()
                assertEquals(MatchSearchPhase.FAILED, search.state.phase)
                assertNotNull(search.state.notice)
                assertNull(search.takeFoundSession())
                assertEquals(MatchSearchPhase.FAILED, search.state.phase)
                search.start(); assertEquals(2, attempts)
                assertEquals(0, transports)
            }
        }
    }

    @Test fun protocolAndQueueErrorsReleaseFailedSessionAndNeverAutoJoinAgain() {
        for (type in listOf("ProtocolError", "Error")) Harness().use { h ->
            h.search.start(); h.wire.emit("Authenticated")
            h.wire.emit(type, """{"code":"QUEUE_REJECTED"}""")
            assertEquals(OnlineConnectionPhase.FAILED, h.sessions.single().connectionPhase)
            h.wire.failure("Connection closed (1006)")
            h.wire.emit("Authenticated")
            h.wire.emit("MatchFound", """{"phase":"DRAFT"}""", "after-failure")
            assertEquals(OnlineConnectionPhase.FAILED, h.sessions.single().connectionPhase)
            assertNull(h.sessions.single().currentMatchId)
            assertNull(h.retries.single().pending)
            h.search.takeFoundSession()
            assertTrue(h.wire.closed)
            assertEquals(MatchSearchPhase.FAILED, h.search.state.phase)
            h.search.start(); assertEquals(2, h.sessions.size)
        }
    }

    @Test fun matchFoundWinsCancellationAndTransfersSameLiveSessionExactlyOnce() = Harness().use { h ->
        h.search.start(); h.wire.emit("Authenticated")
        h.wire.emit("MatchFound", """{"phase":"DRAFT"}""", "room")
        assertEquals(MatchSearchPhase.FOUND, h.search.state.phase)
        assertFalse(h.search.cancel())
        val session = h.search.takeFoundSession()
        assertSame(h.sessions.single(), session)
        assertNull(h.search.takeFoundSession())
        h.search.close()
        assertFalse(h.wire.closed)
        assertEquals("room", session!!.currentMatchId)
        assertFalse(h.wire.commands.contains("QueueLeave"))
    }

    @Test fun recoveredActiveMatchResumesWithoutCreatingAnotherQueue() = Harness().use { h ->
        h.search.start(); h.wire.emit("Authenticated", """{"active_match_id":"existing"}""")
        assertSame(h.sessions.single(), h.search.takeFoundSession())
        assertEquals(listOf("Authenticate", "ResumeMatch"), h.wire.commands)
    }
}
