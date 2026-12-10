package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientSandboxState
import org.mobachess.match.state.OnlineSide
import org.mobachess.match.state.OnlineSquare
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.session.online.OnlineRetryScheduler
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.OnlineGameTransport

class OnlineSandboxTest {
    private class Wire(val incoming: (GameServerMessage)->Unit,val failed: (String)->Unit):OnlineGameTransport {
        val sent=mutableListOf<String>()
        override fun connect(url: String,onOpen: ()->Unit)=onOpen()
        override fun send(message: String) { sent.add(message) }
        override fun close() {}
        override fun close(finalMessage: String?) { finalMessage?.let(sent::add) }
        fun emit(type: String,payload: String,version: Long?=null,requestId: String?=null,matchId: String="sandbox") {
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"$type","match_id":"$matchId",${requestId?.let { "\"request_id\":\"$it\"," } ?: ""}${version?.let { "\"state_version\":$it," } ?: ""}"payload":$payload}"""))
        }
        fun command() = JsonReader().parse(sent.last())
        fun accept(version: Long) = emit("CommandResult", """{"accepted":true,"code":"SUCCESS","applied_version":$version}""", version, command().getString("request_id"))
    }
    private class Retry:OnlineRetryScheduler {
        var action:(()->Unit)?=null
        override fun schedule(delaySeconds: Long,action: ()->Unit):AutoCloseable { this.action=action;return AutoCloseable { this.action=null } }
    }
    private val catalog="""{"enabled":true,"unlimited":true,"catalog":[{"body":"ROOK","hero_id":"PUDGE","title":"Ebisu"}]}"""
    private val kings="""{"id":1,"side":"WHITE","body":"KING","position":{"row":0,"column":0}},{"id":2,"side":"BLACK","body":"KING","position":{"row":7,"column":7}}"""
    private val rook="""{"id":3,"side":"WHITE","body":"ROOK","hero_id":"PUDGE","position":{"row":3,"column":3}}"""
    private fun snapshot(side: String="WHITE",pieces: String=kings)="""{"phase":"ACTIVE","viewer_side":"$side","active_side":"$side","turn_number":1,"move_used":false,"pieces":[$pieces],"clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false},"sandbox":$catalog}"""
    @Test fun sandboxJoinsWithoutQueueAndEditorCommandsUseConfirmedVersion() {
        lateinit var wire:Wire
        val session=OnlineGameSession("wss://localhost/ws/sandbox","alice-local",{it()},createTransport={m,e->Wire(m,e).also { wire=it }},sandbox=true)
        session.use {
            session.connect();wire.emit("Authenticated","{}")
            assertEquals(listOf("Authenticate","SandboxJoin"),wire.sent.map { JsonReader().parse(it).getString("type") })
            wire.emit("MatchFound","""{"phase":"MATCH"}""")
            wire.emit("Snapshot",snapshot(),7)
            val entry=session.sandboxState!!.catalog.single()
            assertTrue(session.sandboxPlace(entry,OnlineSide.BLACK,OnlineSquare(3,3)))
            val command=JsonReader().parse(wire.sent.last())
            assertEquals("SandboxPlace",command.getString("type"));assertEquals(7,command.getLong("expected_version"))
            assertEquals("PUDGE",command.get("payload").getString("hero_id"));assertEquals("BLACK",command.get("payload").getString("side"))
            wire.accept(8);wire.emit("Snapshot",snapshot(pieces="$kings,$rook"),8)
            assertTrue(session.sandboxResetResources());assertEquals("SandboxResetResources",wire.command().getString("type"))
            wire.accept(9);wire.emit("Snapshot",snapshot(pieces="$kings,$rook"),9)
            assertTrue(session.sandboxClear());assertEquals("SandboxClear",wire.command().getString("type"))
            wire.accept(10);wire.emit("Snapshot",snapshot("BLACK"),10);assertEquals(OnlineSide.BLACK,session.state!!.viewerSide)
            assertEquals(2,session.state!!.pieces.size)
        }
        assertTrue(wire.sent.none { JsonReader().parse(it).getString("type") in listOf("QueueJoin","QueueLeave") })
    }
    @Test fun clearWaitsForReceiptAndAppliedSnapshotAndNeverRemovesPiecesLocally() {
        lateinit var wire: Wire
        OnlineGameSession("wss://localhost/ws/sandbox","alice-local",{it()},
            createTransport={m,e->Wire(m,e).also { wire=it }},sandbox=true).use { session ->
            session.connect();wire.emit("Authenticated","{}")
            wire.emit("MatchFound","""{"phase":"MATCH"}""")
            wire.emit("Snapshot",snapshot(pieces="$kings,$rook"),7)
            session.select(3)
            assertTrue(session.sandboxClear())
            val clear=wire.command()
            assertEquals("SandboxClear",clear.getString("type"))
            assertEquals("sandbox",clear.getString("match_id"));assertEquals(7,clear.getLong("expected_version"))
            assertEquals(0,clear.get("payload").size)
            assertNull(session.selectedPiece)
            assertEquals(3,session.state!!.pieces.size)
            assertTrue(session.sandboxEditorPending)
            wire.accept(8)
            assertTrue(session.sandboxEditorPending)
            wire.emit("Snapshot",snapshot(pieces="$kings,$rook"),7)
            assertTrue(session.sandboxEditorPending)
            assertEquals(3,session.state!!.pieces.size)
            wire.emit("Snapshot",snapshot(),8)
            assertFalse(session.sandboxEditorPending)
            assertEquals(8,session.state!!.version)
            assertEquals(listOf("KING","KING"),session.state!!.pieces.map { it.body })
            assertEquals("Доска очищена. Остались два короля.",session.sandboxEditorStatus)
            assertEquals(session.sandboxEditorStatus,session.status)
            wire.emit("Snapshot",snapshot(pieces="$kings,$rook"),7)
            assertEquals(2,session.state!!.pieces.size)
        }
    }
    @Test fun rejectedClearRemainsVisibleAfterServerRepublishesUnchangedSnapshotAndCanBeRetried() {
        lateinit var wire: Wire
        OnlineGameSession("wss://localhost/ws/sandbox","alice-local",{it()},
            createTransport={m,e->Wire(m,e).also { wire=it }},sandbox=true).use { session ->
            session.connect();wire.emit("Authenticated","{}")
            wire.emit("MatchFound","""{"phase":"MATCH"}""")
            wire.emit("Snapshot",snapshot(pieces="$kings,$rook"),7)
            assertTrue(session.sandboxClear())
            val rejected=wire.command().getString("request_id")
            wire.emit("CommandResult","""{"accepted":false,"code":"STALE_VERSION","applied_version":8}""",8,rejected)
            assertFalse(session.sandboxEditorPending)
            wire.emit("Snapshot",snapshot(pieces="$kings,$rook"),8)
            wire.emit("Snapshot",snapshot(pieces="$kings,$rook"),8)
            assertEquals(3,session.state!!.pieces.size)
            assertEquals("Очистка отклонена: STALE_VERSION",session.sandboxEditorStatus)
            assertEquals(session.sandboxEditorStatus,session.status)
            assertTrue(session.sandboxClear())
            assertNotEquals(rejected,wire.command().getString("request_id"))
            assertEquals(8,wire.command().getLong("expected_version"))
            wire.accept(9);wire.emit("Snapshot",snapshot(),9)
            assertEquals(2,session.state!!.pieces.size)
            assertEquals("Доска очищена. Остались два короля.",session.status)
        }
    }
    @Test fun snapshotAloneAndUnrelatedReceiptsCannotConfirmClearAndPendingEditsCannotRace() {
        lateinit var wire: Wire
        val retry=Retry()
        OnlineGameSession("wss://localhost/ws/sandbox","alice-local",{it()},retry,
            createTransport={m,e->Wire(m,e).also { wire=it }},sandbox=true).use { session ->
            assertFalse(session.sandboxClear())
            session.connect();wire.emit("Authenticated","{}")
            wire.emit("MatchFound","""{"phase":"MATCH"}""")
            wire.emit("Snapshot",snapshot(pieces="$kings,$rook"),7)
            assertTrue(session.sandboxClear())
            val request=wire.command().getString("request_id")
            val sent=wire.sent.size
            assertFalse(session.sandboxClear());assertFalse(session.sandboxResetResources())
            assertFalse(session.canEndTurn());session.endTurn()
            assertFalse(session.sandboxPlace(session.sandboxState!!.catalog.single(),OnlineSide.WHITE,OnlineSquare(4,4)))
            assertEquals(sent,wire.sent.size)
            wire.emit("Snapshot",snapshot(),8)
            assertTrue(session.sandboxEditorPending)
            wire.emit("CommandResult","""{"accepted":true,"code":"SUCCESS","applied_version":8}""",8,"other")
            wire.emit("CommandResult","""{"accepted":true,"code":"SUCCESS","applied_version":8}""",8,request,"other-room")
            assertTrue(session.sandboxEditorPending)
            wire.emit("CommandResult","""{"accepted":true,"code":"SUCCESS","applied_version":8}""",8,request)
            assertFalse(session.sandboxEditorPending)
            assertEquals("Доска очищена. Остались два короля.",session.status)
            assertTrue(session.sandboxClear())
            wire.failed("Connection lost")
            assertFalse(session.sandboxEditorPending)
            assertFalse(session.sandboxClear())
            assertEquals("Соединение прервано. Проверьте доску после восстановления.",session.sandboxEditorStatus)
        }
    }
    @Test fun sandboxReconnectJoinsOutsideOldMatchEnvelope() {
        val wires=mutableListOf<Wire>();val retry=Retry()
        OnlineGameSession("wss://localhost/ws/sandbox","alice-local",{it()},retry,
            createTransport={m,e->Wire(m,e).also(wires::add)},sandbox=true).use { s ->
            s.connect();wires[0].emit("Authenticated","{}")
            wires[0].emit("MatchFound","""{"phase":"MATCH"}""");wires[0].emit("Snapshot",snapshot(),1)
            wires[0].failed("Connection lost");retry.action!!.invoke();wires[1].emit("Authenticated","{}")
            val join=JsonReader().parse(wires[1].sent.last())
            assertEquals("SandboxJoin",join.getString("type"));assertTrue(join.get("match_id")==null||join.get("match_id").isNull)
        }
    }
    @Test fun regularMatchCannotSendSandboxCommandsAndMetadataIsRequired() {
        val metadata=ClientSandboxState.decode(JsonReader().parse(catalog))
        assertTrue(metadata.unlimited);assertEquals("PUDGE",metadata.catalog.single().heroId)
        assertThrows(IllegalArgumentException::class.java) { ClientSandboxState.decode(null) }
        OnlineGameSession("wss://localhost/ws","alice-local",{it()}).use {
            assertFalse(it.sandboxPlace(metadata.catalog.single(),OnlineSide.WHITE,OnlineSquare(1,1)))
        }
    }
}
