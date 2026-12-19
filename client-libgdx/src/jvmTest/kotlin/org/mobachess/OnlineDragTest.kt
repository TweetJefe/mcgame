package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.OnlineSquare
import org.mobachess.presentation.OnlineBoardDrag
import org.mobachess.render.BoardGeometry
import org.mobachess.render.Point
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.*
import model.Position

class OnlineDragTest {
    private class Wire(val incoming:(GameServerMessage)->Unit):OnlineGameTransport {
        val sent=mutableListOf<String>()
        override fun connect(url:String,onOpen:()->Unit)=onOpen()
        override fun send(message:String) { sent.add(message) }
        override fun close() {}
        override fun close(finalMessage:String?) {}
        fun emit(type:String,payload:String,version:Long=1,request:String?=null) {
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"$type","match_id":"drag","state_version":$version,"request_id":${request?.let { "\"$it\"" } ?: "null"},"payload":$payload}"""))
        }
        fun last()=JsonReader().parse(sent.last())
        fun moves()=sent.map { JsonReader().parse(it) }.filter { it.getString("type")=="MovePiece" }
    }
    private class Fixture:AutoCloseable {
        lateinit var wire:Wire
        val session=OnlineGameSession("wss://local/ws","test",{it()},createTransport={m,_->Wire(m).also { wire=it }})
        val geometry=BoardGeometry()
        val drag=OnlineBoardDrag(session,geometry)
        val origin=OnlineSquare(3,3);val destination=OnlineSquare(4,3)
        val home=geometry.anchor(Position(3,3));val end=geometry.anchor(Position(4,3))
        init { session.connect();wire.emit("Authenticated","{}");wire.emit("MatchFound","""{"phase":"MATCH"}""");snapshot(1,false) }
        fun snapshot(v:Long,moved:Boolean) {
            val event=if(moved) """{"id":1,"kind":"MOVE","turn_number":1,"actor_id":3,"from_position":{"row":3,"column":3},"to_position":{"row":4,"column":3}}""" else ""
            wire.emit("Snapshot","""{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":$moved,
              "pieces":[{"id":3,"side":"WHITE","body":"ROOK","position":{"row":${if(moved) 4 else 3},"column":3},"move_available":${!moved}},
              {"id":4,"side":"BLACK","body":"ROOK","position":{"row":6,"column":6},"move_available":false}],
              "events":[$event],"clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}""",v)
        }
        fun begin() { session.select(3);assertTrue(drag.begin(session.state!!.pieces.first(),home));drag.move(end);repeat(5){drag.update(.05f)} }
        fun targets(valid:Boolean=true) {
            val request=wire.sent.map { JsonReader().parse(it) }.last { it.getString("type")=="GetTargets" }.getString("request_id")
            wire.emit("Targets","""{"piece_id":3,"targets":[${if(valid) """{"row":4,"column":3}""" else ""}]}""",request=request)
        }
        override fun close()=session.close()
    }
    @Test fun draggingNeverChangesTheBoardUntilServerConfirmationAndDoesNotSnapBack()=Fixture().use { f ->
        f.begin();f.targets();assertTrue(f.drag.isFloating(3));assertEquals(f.origin,f.session.state!!.pieces.first().position)
        f.drag.release(f.end,f.destination,null)
        assertEquals(1,f.wire.moves().size);assertEquals(f.origin,f.session.state!!.pieces.first().position)
        f.drag.update(.05f);val atDrop=f.drag.pose(f.session.state!!.pieces.first()).anchor
        f.snapshot(2,true);f.drag.update(.01f)
        assertEquals(3, f.session.selectedPiece)
        assertFalse(f.session.targetsPending)
        assertEquals(f.destination,f.session.state!!.pieces.first().position)
        val pose=f.session.movements.active.single().pose(f.geometry)
        assertEquals(atDrop.x,pose.anchor.x,.001f);assertEquals(atDrop.y,pose.anchor.y,.001f)
        f.session.movements.update(1f);assertTrue(f.session.movements.active.isEmpty())
    }
    @Test fun releaseWaitsForServerTargetsAndOnlySendsOneMove()=Fixture().use { f ->
        f.begin();assertTrue(f.session.targetsPending)
        f.drag.release(f.end,f.destination,null);f.drag.update(.05f);assertTrue(f.wire.moves().isEmpty())
        f.targets();assertFalse(f.session.targetsPending);f.drag.update(.05f)
        assertEquals(1,f.wire.moves().size);f.drag.update(.05f);assertEquals(1,f.wire.moves().size)
    }
    @Test fun invalidDropOrOutsideBoardReturnsWithoutSending() {
        for(outside in listOf(false,true)) Fixture().use { f ->
            f.begin();f.targets(false)
            f.drag.release(f.end,if(outside) null else f.destination,null)
            repeat(8){f.drag.update(.05f)}
            assertTrue(f.wire.moves().isEmpty());assertNull(f.drag.pieceId);assertEquals(f.origin,f.session.state!!.pieces.first().position)
        }
    }
    @Test fun rejectedMoveReturnsFromItsCurrentVisualPosition()=Fixture().use { f ->
        f.begin();f.targets();f.drag.release(f.end,f.destination,null)
        val request=f.wire.moves().single().getString("request_id")
        f.wire.emit("CommandResult","""{"accepted":false,"code":"KING_IN_CHECK"}""",request=request)
        assertEquals(3, f.session.selectedPiece)
        assertTrue(f.session.targetsPending)
        f.targets()
        assertTrue(f.destination in f.session.targets)
        f.drag.update(.01f);assertTrue(f.drag.isFloating(3))
        repeat(8){f.drag.update(.05f)}
        assertNull(f.drag.pieceId);assertEquals(f.origin,f.session.state!!.pieces.first().position)
    }
    @Test fun cancelAndReconnectNeverSubmitAnOldDrop()=Fixture().use { f ->
        f.begin();f.drag.cancel();f.session.clearSelection();f.targets();assertFalse(f.drag.isFloating(3))
        assertTrue(f.wire.moves().isEmpty())
        f.begin();f.session.connect();f.drag.update(.05f);assertNull(f.drag.pieceId)
        assertTrue(f.wire.moves().isEmpty())
    }
    @Test fun quickClickKeepsSelectionAndEnemyCannotBeDragged()=Fixture().use { f ->
        f.session.select(3);f.drag.begin(f.session.state!!.pieces.first(),f.home)
        assertFalse(f.drag.release(f.home,f.origin,null));assertEquals(3,f.session.selectedPiece)
        assertTrue(f.wire.moves().isEmpty());assertFalse(f.drag.begin(f.session.state!!.pieces.last(),Point(0f,0f)))
    }
}
