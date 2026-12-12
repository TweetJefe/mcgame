package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.session.online.OnlineCompletionStatus
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.session.online.OnlineRetryScheduler
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.OnlineGameTransport
import org.mobachess.transport.platform.GameAdmission
import java.util.concurrent.CompletableFuture

class PlatformOnlineSessionTest {
    private class Wire(private val incoming: (GameServerMessage) -> Unit, val failure: (String) -> Unit) : OnlineGameTransport {
        var endpoint: String? = null
        val sent = mutableListOf<String>()
        var closed = false
        override fun connect(url: String, onOpen: () -> Unit) { endpoint = url; onOpen() }
        override fun send(message: String) { sent.add(message) }
        override fun close() { closed = true }
        override fun close(finalMessage: String?) { closed = true }
        fun emit(type: String, payload: String, match: String? = null) {
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"$type","match_id":${match?.let { "\"$it\"" } ?: "null"},"payload":$payload}"""))
        }
    }
    private class Retry : OnlineRetryScheduler {
        var pending: (() -> Unit)? = null
        override fun schedule(delaySeconds: Long, action: () -> Unit): AutoCloseable {
            pending = action
            return AutoCloseable { pending = null }
        }
    }
    private fun admission(number: Int) = GameAdmission("fresh-$number", "2026-12-02T12:00:45Z", "wss://server-$number/ws", "player")

    @Test fun everyReconnectWaitsForANewTicketAndUsesItsServerUrl() {
        val tickets = mutableListOf<CompletableFuture<GameAdmission>>()
        val wires = mutableListOf<Wire>()
        val retry = Retry()
        OnlineGameSession("wss://unused", "obsolete", { it() }, retry,
            createTransport = { message, error -> Wire(message, error).also { wires.add(it) } },
            ticketSupplier = { CompletableFuture<GameAdmission>().also { tickets.add(it) } }).use { session ->
            session.connect(); assertTrue(wires.isEmpty())
            tickets[0].complete(admission(1))
            assertEquals("wss://server-1/ws", wires[0].endpoint)
            assertEquals("fresh-1", JsonReader().parse(wires[0].sent.single()).get("payload").getString("ticket"))
            wires[0].emit("Authenticated", "{}")
            wires[0].emit("MatchFound", """{"phase":"MATCH"}""", "room")
            wires[0].failure("Connection closed (1006): server at wss://server-1/ws")
            assertEquals("Связь потеряна. Повторная попытка через 1 сек…", session.status)
            retry.pending!!.invoke()
            assertEquals(2, tickets.size); assertEquals(1, wires.size)
            tickets[1].complete(admission(2))
            assertEquals("wss://server-2/ws", wires[1].endpoint)
            wires[1].emit("Authenticated", "{}")
            val resumed = JsonReader().parse(wires[1].sent.last())
            assertEquals("ResumeMatch", resumed.getString("type")); assertEquals("room", resumed.getString("match_id"))
            assertEquals("room", session.currentMatchId)
        }
    }

    @Test fun invitationIsNeededUntilMatchFoundAndReconnectResumesOnlyThatRoom() {
        val retry = Retry()
        val wires = mutableListOf<Wire>()
        var invitations = 0
        var resumes = 0
        OnlineGameSession("wss://unused", "obsolete", { it() }, retry,
            createTransport = { message, error -> Wire(message, error).also { wires.add(it) } },
            ticketSupplier = { invitations++; CompletableFuture.completedFuture(admission(1)) },
            resumeTicketSupplier = { resumes++; CompletableFuture.completedFuture(admission(2)) }).use { session ->
            session.connect()
            wires.last().failure("Disconnected while waiting")
            retry.pending!!.invoke()
            assertEquals(2, invitations)
            assertEquals(0, resumes)
            wires.last().emit("MatchFound", """{"phase":"DRAFT"}""", "friend-match")
            wires.last().failure("Disconnected in draft")
            retry.pending!!.invoke()
            assertEquals(1, resumes)
            wires.last().emit("Authenticated", "{}")
            val request = JsonReader().parse(wires.last().sent.last())
            assertEquals("ResumeMatch", request.getString("type"))
            assertEquals("friend-match", request.getString("match_id"))
        }
    }

    @Test fun lateTicketAfterCloseNeverCreatesOrAuthenticatesATransport() {
        val ticket = CompletableFuture<GameAdmission>()
        var created = 0
        val session = OnlineGameSession("wss://unused", "obsolete", { it() },
            createTransport = { message, error -> created++; Wire(message, error) }, ticketSupplier = { ticket })
        session.connect(); session.close(); ticket.complete(admission(1))
        assertEquals(0, created)
    }

    @Test fun storageDeliveryStatesAreExplicitAndNeverExposeRawServerPayload() {
        lateinit var wire: Wire
        OnlineGameSession("wss://unused", "ticket", { it() },
            createTransport = { message, error -> Wire(message, error).also { wire = it } }).use { session ->
            session.connect(); wire.emit("Authenticated", "{}")
            wire.emit("MatchFound", """{"phase":"MATCH"}""", "room")
            wire.emit("StorageStatus", """{"storage":"LOCAL_ONLY","delivery_state":"PENDING","secret":"raw-secret"}""", "room")
            assertEquals(OnlineCompletionStatus.PENDING, session.completionStatus)
            assertFalse(session.storageStatus!!.contains("raw-secret"))
            wire.emit("StorageStatus", """{"storage":"LOCAL_ONLY","delivery_state":"BLOCKED"}""", "room")
            assertEquals(OnlineCompletionStatus.BLOCKED, session.completionStatus)
            wire.emit("StorageStatus", """{"storage":"UNAVAILABLE"}""", "room")
            assertEquals(OnlineCompletionStatus.UNAVAILABLE, session.completionStatus)
            wire.emit("StorageStatus", """{"storage":"BACKEND_CONFIRMED","delivery_state":"CONFIRMED"}""", "room")
            assertEquals(OnlineCompletionStatus.BACKEND_CONFIRMED, session.completionStatus)
            wire.emit("StorageStatus", """{"storage":"LOCAL_ONLY","delivery_state":"PENDING"}""", "room")
            assertEquals(OnlineCompletionStatus.BACKEND_CONFIRMED, session.completionStatus)
            wire.emit("StorageStatus", """{"storage":"UNAVAILABLE"}""", "other-room")
            assertEquals(OnlineCompletionStatus.BACKEND_CONFIRMED, session.completionStatus)
        }
    }
    @Test fun authorizedSandboxRequestsFreshAdmissionForEveryReconnectAndNeverJoinsMobaQueue() {
        val retry = Retry()
        val tickets = mutableListOf<CompletableFuture<GameAdmission>>()
        val wires = mutableListOf<Wire>()
        OnlineGameSession("", "", { it() }, retry,
            createTransport = { message, error -> Wire(message, error).also(wires::add) },
            ticketSupplier = { CompletableFuture<GameAdmission>().also(tickets::add) }, sandbox=true).use { session ->
            session.connect()
            assertEquals(1, tickets.size); assertTrue(wires.isEmpty())
            tickets[0].complete(GameAdmission("sandbox-1", "later", "wss://chosen-1.test/ws/sandbox", "player"))
            assertEquals("wss://chosen-1.test/ws/sandbox", wires[0].endpoint)
            assertEquals("sandbox-1", JsonReader().parse(wires[0].sent.single()).get("payload").getString("ticket"))
            wires[0].emit("Authenticated", "{}")
            assertEquals("SandboxJoin", JsonReader().parse(wires[0].sent.last()).getString("type"))
            wires[0].emit("MatchFound", """{"phase":"MATCH"}""", "sandbox-room")
            wires[0].failure("Connection closed (1006)")
            retry.pending!!.invoke()
            assertEquals(2, tickets.size); assertEquals(1, wires.size)
            tickets[1].complete(GameAdmission("sandbox-2", "later", "wss://chosen-2.test/ws/sandbox", "player"))
            assertEquals("wss://chosen-2.test/ws/sandbox", wires[1].endpoint)
            wires[1].emit("Authenticated", "{}")
            val join = JsonReader().parse(wires[1].sent.last())
            assertEquals("SandboxJoin", join.getString("type"))
            assertNull(join.get("match_id"))
            assertTrue(wires.flatMap { it.sent }.none { JsonReader().parse(it).getString("type") in setOf("QueueJoin", "QueueLeave", "ResumeMatch") })
        }
    }

    @Test fun sandboxSupplierConstructorKeepsSandboxModeAndAuthorizationFailureNeverFallsBack() {
        val ticket = CompletableFuture<GameAdmission>()
        OnlineGameSession(dispatch={ it() }, ticketSupplier={ ticket }, sandbox=true).use { session ->
            assertTrue(session.sandbox)
            session.connect()
            ticket.completeExceptionally(org.mobachess.transport.platform.PlatformFailure(403, "Доступ к песочнице отклонён"))
            assertFalse(session.connected)
            assertEquals("Доступ к песочнице отклонён", session.status)
            assertNull(session.currentMatchId)
        }
    }

}
