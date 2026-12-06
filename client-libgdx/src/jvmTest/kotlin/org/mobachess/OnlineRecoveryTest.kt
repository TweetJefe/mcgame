package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.*

class OnlineRecoveryTest {
    private fun state(white:Long=100_000_000_000, black:Long=200_000_000_000, identity:Int=1_234_567_890)=ClientGameState.decode("saved",19,JsonReader().parse("""
      {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":7,"move_used":false,"pieces":[
      {"id":$identity,"side":"BLACK","body":"KNIGHT","hero_id":"CLOWNGANGER","position":{"row":3,"column":6}}],
      "clock":{"white_ns":$white,"black_ns":$black,"running_side":"WHITE"},"outcome":{"finished":false}}
    """))
    @Test fun recoveryPreservesOpaqueIdentityAndAuthoritativeStateWhileClockMayAdvanceOnlyForLiveTime() {
        val before=state(); val after=state(white=98_500_000_000)
        OnlineRecoveryChecks.sameConfirmed(before,after)
        OnlineRecoveryChecks.pausedClock(before,after,elapsedMs=12000,downtimeMs=10000)
    }
    @Test(expected=IllegalStateException::class) fun recoveryRejectsRegeneratedOpaqueIdentity() {
        OnlineRecoveryChecks.sameConfirmed(state(),state(identity=1_234_567_891))
    }
    @Test(expected=IllegalStateException::class) fun downtimeCannotBeChargedAsOrdinaryDisconnectTime() {
        OnlineRecoveryChecks.pausedClock(state(),state(white=88_000_000_000),elapsedMs=12000,downtimeMs=10000)
    }
    @Test(expected=IllegalStateException::class) fun inactiveClockCannotBeChangedAcrossRecovery() {
        OnlineRecoveryChecks.pausedClock(state(),state(black=199_000_000_000),elapsedMs=12000,downtimeMs=10000)
    }
    private class Fake(private val incoming:(GameServerMessage)->Unit):OnlineGameTransport {
        val sent=mutableListOf<String>()
        override fun connect(url:String,onOpen:()->Unit)=onOpen()
        override fun send(message:String){sent.add(message)}
        override fun close(){}
        override fun close(finalMessage:String?){}
        fun emit(type:String,payload:String,match:String?=null,version:Long?=null) {
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"$type","state_version":${version?:"null"},"match_id":${match?.let { "\"$it\"" }?:"null"},"payload":$payload}"""))
        }
    }
    @Test fun freshClientDiscoversActiveRoomAndResumesWithoutJoiningQueueOrInventingBoard() {
        lateinit var wire:Fake
        OnlineGameSession("wss://unused","ticket",{it()},createTransport={message,_->Fake(message).also { wire=it }}).use { session->
            session.connect(); wire.emit("Authenticated","""{"active_match_id":"persisted-room"}""")
            val sent=wire.sent.map { JsonReader().parse(it) }
            assertEquals(listOf("Authenticate","ResumeMatch"),sent.map { it.getString("type") })
            assertEquals("persisted-room",sent.last().getString("match_id")); assertNull(session.state); assertNull(session.draftState)
            wire.emit("Snapshot","""{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":false,"pieces":[],"clock":{"white_ns":99,"black_ns":99},"outcome":{"finished":false}}""",match="persisted-room",version=1)
            assertEquals(org.mobachess.session.online.OnlineMatchPhase.MATCH,session.matchPhase)
            assertEquals(1L,session.state!!.version)
        }
    }
    @Test fun ordinaryReconnectKeepsItsExistingMatchIdRatherThanReplacingItFromDiscovery() {
        lateinit var wire:Fake
        OnlineGameSession("wss://unused","ticket",{it()},createTransport={message,_->Fake(message).also { wire=it }}).use { session->
            session.connect(); wire.emit("Authenticated","{}")
            wire.emit("MatchFound","""{"phase":"MATCH"}""",match="existing-room")
            session.connect(); wire.emit("Authenticated","""{"active_match_id":"different-room"}""")
            val resume=JsonReader().parse(wire.sent.last())
            assertEquals("ResumeMatch",resume.getString("type")); assertEquals("existing-room",resume.getString("match_id"))
        }
    }
}
