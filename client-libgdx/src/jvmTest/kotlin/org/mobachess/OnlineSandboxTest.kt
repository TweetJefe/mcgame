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
        fun emit(type: String,payload: String,version: Long?=null) {
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"$type","match_id":"sandbox",${version?.let { "\"state_version\":$it," } ?: ""}"payload":$payload}"""))
        }
    }
    private class Retry:OnlineRetryScheduler {
        var action:(()->Unit)?=null
        override fun schedule(delaySeconds: Long,action: ()->Unit):AutoCloseable { this.action=action;return AutoCloseable { this.action=null } }
    }
    private val catalog="""{"enabled":true,"unlimited":true,"catalog":[{"body":"ROOK","hero_id":"PUDGE","title":"Ebisu"}]}"""
    private fun snapshot(side: String="WHITE")="""{"phase":"ACTIVE","viewer_side":"$side","active_side":"$side","turn_number":1,"move_used":false,"pieces":[],"clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false},"sandbox":$catalog}"""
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
            session.sandboxResetResources();assertEquals("SandboxResetResources",JsonReader().parse(wire.sent.last()).getString("type"))
            session.sandboxClear();assertEquals("SandboxClear",JsonReader().parse(wire.sent.last()).getString("type"))
            wire.emit("Snapshot",snapshot("BLACK"),8);assertEquals(OnlineSide.BLACK,session.state!!.viewerSide)
        }
        assertTrue(wire.sent.none { JsonReader().parse(it).getString("type") in listOf("QueueJoin","QueueLeave") })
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
