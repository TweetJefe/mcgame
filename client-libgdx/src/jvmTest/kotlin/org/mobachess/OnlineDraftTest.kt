package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.*
import org.mobachess.session.online.*
import org.mobachess.transport.game.*

class OnlineDraftTest {
    private fun payload(phase: String="SELECTION", step: Int=0, clock: Int=30000, available: String="[\"ZEUS\"]", expectedSide: String = "WHITE") = """
      {"phase":"$phase","step":$step,"viewer_side":"WHITE","expected":${if(phase=="SELECTION") "{\"side\":\"$expectedSide\",\"kind\":\"BAN\"}" else "null"},
      "catalog":[{"id":"ZEUS","display_name":"Зевс","role":"ROOK"}],"quotas":{"ROOK":1},"order":[{"side":"WHITE","kind":"BAN"}],
      "bans":[],"rosters":{"WHITE":["ZEUS"],"BLACK":[]},"available_heroes":$available,
      "assignments":[{"hero_id":"ZEUS","side":"WHITE","square":{"row":0,"column":0}}],"placement_targets":{"ZEUS":[{"row":0,"column":7}]},
      "clocks":{"action_ms":$clock,"reserve_ms":{"WHITE":15000,"BLACK":14000},"preparation_ms":15000},
      "actions":[{"index":0,"side":"BLACK","kind":"PICK","hero_id":"GINSENG","automatic":true,"elapsed_ms":30000}]}
    """
    private fun draft(version:Long=1, phase:String="SELECTION",step:Int=0,clock:Int=30000)=ClientDraftState.decode("draft",version,JsonReader().parse(payload(phase,step,clock)))
    @Test fun typedSnapshotRetainsServerOrderActionsAndImmutableNestedCollections() {
        val state=draft()
        assertEquals(OnlineDraftActionKind.BAN,state.expected!!.kind)
        assertEquals("ROOK",state.catalog.single().role)
        assertTrue(state.actions.single().automatic); assertEquals(30000L,state.actions.single().elapsedMs)
        assertEquals(14000L,state.clocks.reserveMs[OnlineSide.BLACK])
        try { (state.rosters[OnlineSide.WHITE] as MutableList).clear(); fail("Mutable roster") } catch(_:UnsupportedOperationException){}
        try { (state.placementTargets["ZEUS"] as MutableList).clear(); fail("Mutable legal targets") } catch(_:UnsupportedOperationException){}
        try { (state.quotas as MutableMap).clear(); fail("Mutable quotas") } catch(_:UnsupportedOperationException){}
    }
    @Test fun clockOnlyRevisionCannotReplaceStructuralStateAndOldRevisionCannotRewindClocks() {
        val current=draft(8,step=5)
        val tick=ClientDraftReducer.apply(current,draft(8,step=1,clock=25000))
        assertEquals(5,tick.step); assertEquals(25000L,tick.clocks.actionMs); assertSame(current.actions,tick.actions)
        assertSame(tick,ClientDraftReducer.apply(tick,draft(7)))
        assertEquals(OnlineDraftPhase.PREPARATION,ClientDraftReducer.apply(tick,draft(9,"PREPARATION")).phase)
    }
    private class Fake(val incoming:(GameServerMessage)->Unit, val failure: (String) -> Unit = {}):OnlineGameTransport {
        val sent=mutableListOf<String>()
        override fun connect(url:String,onOpen:()->Unit)=onOpen()
        override fun send(message:String){sent.add(message)}
        override fun close(){}
        override fun close(finalMessage:String?){finalMessage?.let(::send)}
        fun emit(type:String,version:Long?=null,payload:String="{}",match:String?="draft", request:String?=null) {
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"$type","request_id":${request?.let { "\"$it\"" }?:"null"},"match_id":${match?.let { "\"$it\"" }?:"null"},"state_version":${version?:"null"},"payload":$payload}"""))
        }
    }
    private class Harness(initialPresence: Boolean = true, sandbox: Boolean = false):AutoCloseable {
        val transports=mutableListOf<Fake>()
        val session=OnlineGameSession("wss://unused","ticket",{it()},createTransport={message,error->Fake(message,error).also(transports::add)}, sandbox = sandbox)
        val wire get()=transports.last()
        fun online(side: String = "WHITE") { wire.emit("DraftPresence", payload="""{"player_side":"$side","connected":true,"reconnect_remaining_ms":null}""") }
        init {
            session.connect(); wire.emit("Authenticated",match=null)
            wire.emit("MatchFound",payload="""{"side":"WHITE","rules_scope":"draft-v1","phase":"SELECTION"}""")
            if (initialPresence) { online(); online("BLACK") }
        }
        override fun close()=session.close()
    }

    @Test fun opponentNicknameSurvivesClockUpdatesRejectsStaleSnapshotsAndResetsForNewMatch() {
        fun named(name: String) = payload().trim().dropLast(1) +
            ",\"player_names\":{\"WHITE\":\"PlayerOne\",\"BLACK\":\"$name\"}}"
        Harness().use { h ->
            h.wire.emit("DraftSnapshot", 8, named("Соперник"))
            assertEquals("Соперник", h.session.opponentName)
            h.wire.emit("DraftSnapshot", 8, payload(clock=19000))
            assertEquals("Соперник", h.session.opponentName)
            h.wire.emit("DraftSnapshot", 7, named("Устаревший"))
            assertEquals("Соперник", h.session.opponentName)
            h.wire.emit("DraftSnapshot", 9, named("НовоеИмя"))
            assertEquals("НовоеИмя", h.session.opponentName)
            h.wire.emit("MatchFound", payload="""{"side":"WHITE","rules_scope":"draft-v1","phase":"SELECTION"}""", match="new-draft")
            h.wire.emit("DraftSnapshot", 1, payload(), match="new-draft")
            assertNull(h.session.opponentName)
        }
    }

    @Test fun sessionNeverAutopicksAndUsesDraftRevisionAndServerAvailabilityForExplicitCommands() {
        Harness().use { h->
            h.wire.emit("DraftSnapshot",41,payload())
            assertNull(h.session.state); assertEquals(OnlineMatchPhase.DRAFT,h.session.matchPhase)
            assertEquals(listOf("Authenticate","QueueJoin"),h.wire.sent.map { JsonReader().parse(it).getString("type") })
            assertFalse(h.session.pickHero("ZEUS")); assertFalse(h.session.banHero("PUDGE")); assertTrue(h.session.banHero("ZEUS"))
            val command=JsonReader().parse(h.wire.sent.last())
            assertEquals("DraftBan",command.getString("type")); assertEquals(41L,command.getLong("expected_version")); assertEquals("ZEUS",command.get("payload").getString("hero_id"))
        }
    }
    @Test fun preparationCommandsUseOnlyOwnServerTargetsAndDoNotModifyConfirmedAssignments() {
        Harness().use { h->
            h.wire.emit("DraftSnapshot",52,payload("PREPARATION",available="[]"))
            val before=h.session.draftState!!
            assertFalse(h.session.banHero("ZEUS")); assertFalse(h.session.placeHero("PUDGE",OnlineSquare(0,7)))
            assertFalse(h.session.placeHero("ZEUS",OnlineSquare(4,4)))
            assertTrue(h.session.placeHero("ZEUS",OnlineSquare(0,7)))
            val command=JsonReader().parse(h.wire.sent.last()); assertEquals("PlaceHero",command.getString("type")); assertEquals(52L,command.getLong("expected_version"))
            assertEquals(7,command.get("payload").get("square").getInt("column")); assertSame(before,h.session.draftState)
            assertTrue(h.session.clearHeroPlacement("ZEUS")); assertEquals("ClearHeroPlacement",JsonReader().parse(h.wire.sent.last()).getString("type"))
        }
    }
    private val game="""{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":false,"pieces":[],"clock":{"white_ns":99,"black_ns":99},"outcome":{"finished":false}}"""
    @Test fun draftNotifiesOncePerOwnStepAfterPresenceAndNeverForClockOrResume() {
        Harness(initialPresence = false).use { h ->
            var cues = 0
            h.session.onYourTurn = { cues++ }
            h.wire.emit("DraftSnapshot", 1, payload())
            h.online()
            assertEquals(0, cues)
            h.online("BLACK")
            assertEquals(1, cues)
            h.wire.emit("DraftSnapshot", 1, payload(clock = 10000))
            h.session.connect()
            h.wire.emit("Authenticated", match = null)
            h.online()
            h.online("BLACK")
            h.wire.emit("DraftSnapshot", 1, payload(clock = 8000))
            h.wire.emit("DraftSnapshot", 2, payload(step = 1, expectedSide = "BLACK"))
            assertEquals(1, cues)
            h.wire.emit("DraftSnapshot", 3, payload(step = 2))
            assertEquals(2, cues)
            h.wire.emit("DraftSnapshot", 4, payload("PREPARATION", step = 16))
            assertEquals(2, cues)
        }
    }

    @Test fun gameNotifiesOnlyOnConfirmedOwnTurnsIncludingFirstAndExtraTurn() {
        Harness().use { h ->
            var cues = 0
            h.session.onYourTurn = { cues++ }
            h.wire.emit("MatchStarted", payload = """{"side":"WHITE","rules_scope":"draft-v1"}""")
            fun snapshot(version: Long, turn: Int, side: String, finished: Boolean = false) {
                val state = """{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"$side","turn_number":$turn,
                    "move_used":false,"pieces":[],"clock":{"white_ns":99,"black_ns":99},"outcome":{"finished":$finished}}"""
                h.wire.emit("Snapshot", version, state)
            }
            snapshot(1, 1, "WHITE")
            assertEquals(1, cues)
            snapshot(1, 1, "WHITE")
            snapshot(2, 1, "WHITE")
            snapshot(3, 2, "BLACK")
            snapshot(1, 1, "WHITE")
            assertEquals(1, cues)
            snapshot(4, 3, "WHITE")
            assertEquals(2, cues)
            h.session.connect()
            h.wire.emit("Authenticated", match = null)
            snapshot(4, 3, "WHITE")
            assertEquals(2, cues)
            snapshot(5, 5, "WHITE")
            assertEquals(3, cues)
            snapshot(6, 7, "WHITE", finished = true)
            assertEquals(3, cues)
        }
    }

    @Test fun blackWaitsForTheirFirstTurn() {
        Harness().use { h ->
            var cues = 0
            h.session.onYourTurn = { cues++ }
            h.wire.emit("MatchStarted", payload = """{"side":"BLACK","rules_scope":"draft-v1"}""")
            fun view(turn: Int, active: String) = """{"phase":"ACTIVE","viewer_side":"BLACK","active_side":"$active",
                "turn_number":$turn,"move_used":false,"pieces":[],"clock":{"white_ns":90,"black_ns":90},"outcome":{"finished":false}}"""
            h.wire.emit("Snapshot", 1, view(1, "WHITE"))
            assertEquals(0, cues)
            h.wire.emit("Snapshot", 2, view(2, "BLACK"))
            assertEquals(1, cues)
        }
    }

    @Test fun sandboxDoesNotAnnounceTurns() {
        Harness(sandbox = true).use { h ->
            var cues = 0
            h.session.onYourTurn = { cues++ }
            h.wire.emit("MatchStarted", payload = """{"side":"WHITE","rules_scope":"sandbox"}""")
            val sandbox = game.dropLast(1) + ""","sandbox":{"enabled":true,"catalog":[{"body":"PAWN","title":"Пешка"}]}}"""
            h.wire.emit("Snapshot", 1, sandbox)
            assertNotNull(h.session.state)
            assertEquals(0, cues)
        }
    }

    @Test fun matchStartedSeparatesDraftRevisionFromGameVersionAndRepeatedStartDoesNotResetBoard() {
        Harness().use { h->
            h.wire.emit("DraftSnapshot",60,payload("COMPLETE",available="[]"))
            h.wire.emit("Snapshot",1,game); assertNull(h.session.state)
            h.wire.emit("MatchStarted",payload="""{"side":"WHITE","rules_scope":"draft-v1","draft_version":60}""")
            h.wire.emit("Snapshot",1,game); val confirmed=h.session.state!!
            assertEquals(1L,confirmed.version); assertEquals(60L,h.session.matchStart!!.draftVersion)
            h.wire.emit("MatchStarted",payload="""{"side":"WHITE","rules_scope":"draft-v1","draft_version":60}""")
            assertSame(confirmed,h.session.state)
            h.wire.emit("DraftSnapshot",61,payload("PREPARATION",available="[]"))
            assertEquals(OnlineMatchPhase.MATCH,h.session.matchPhase); assertEquals(60L,h.session.draftState!!.version)
            assertFalse(h.session.placeHero("ZEUS",OnlineSquare(0,7)))
        }
    }
    @Test fun reconnectDuringDraftResumesSameMatchAndDoesNotInventGameBoardOrSelections() {
        Harness().use { h->
            h.wire.emit("DraftSnapshot",8,payload())
            h.session.connect(); h.wire.emit("Authenticated",match=null)
            val resume=JsonReader().parse(h.wire.sent.last())
            assertEquals("ResumeMatch",resume.getString("type")); assertEquals(8L,resume.getLong("expected_version"))
            h.wire.emit("DraftSnapshot",8,payload(clock=19000))
            assertEquals(19000L,h.session.draftState!!.clocks.actionMs); assertNull(h.session.state); assertNull(h.session.selectedPiece)
            assertFalse(h.wire.sent.any { JsonReader().parse(it).getString("type") in setOf("DraftBan","DraftPick") })
        }
    }
    @Test fun resignDuringEachLiveDraftPhaseUsesDraftVersionAndWaitsForTerminalEvent() {
        for (phase in listOf("SELECTION", "PREPARATION", "COMPLETE")) Harness().use { h ->
            h.wire.emit("DraftSnapshot", 41, payload(phase))
            assertTrue(h.session.resign())
            val command = JsonReader().parse(h.wire.sent.last())
            assertEquals("Resign", command.getString("type"))
            assertEquals(41L, command.getLong("expected_version"))
            assertEquals(0, command.get("payload").size)
            assertTrue(h.session.draftResignPending)
            assertFalse(h.session.resign())
            assertFalse(h.session.canDraftChoose("ZEUS"))
            assertFalse(h.session.placeHero("ZEUS", OnlineSquare(0, 7)))
            assertEquals(OnlineMatchPhase.DRAFT, h.session.matchPhase)
            h.wire.emit("CommandResult", 42, """{"accepted":true,"code":"MATCH_CANCELLED"}""", request=command.getString("request_id"))
            assertEquals(OnlineMatchPhase.DRAFT, h.session.matchPhase)
            h.wire.emit("MatchCancelled", 42, """{"reason":"DRAFT_RESIGNED","player_side":"WHITE"}""")
            assertEquals(OnlineMatchPhase.CANCELLED, h.session.matchPhase)
            assertFalse(h.session.draftResignPending)
            assertNull(h.session.state)
        }
    }

    @Test fun repeatedDepartureFlagSurvivesClockUpdatesAndReportsBothOutcomes() {
        for (leaver in listOf("WHITE", "BLACK")) Harness().use { h ->
            val flagged = payload().trim().dropLast(1) + ",\"resign_counts_as_loss\":true}"
            h.wire.emit("DraftSnapshot", 8, flagged)
            assertTrue(h.session.draftState!!.resignCountsAsLoss)
            h.wire.emit("DraftSnapshot", 8, flagged)
            assertTrue(h.session.draftState!!.resignCountsAsLoss)
            h.wire.emit("MatchCancelled", 9,
                """{"reason":"DRAFT_RESIGNED_PENALTY","player_side":"$leaver"}""")
            assertEquals(OnlineMatchPhase.CANCELLED, h.session.matchPhase)
            assertTrue(h.session.status.contains(if (leaver == "WHITE") "поражение" else "победа"))
        }
    }

    @Test fun rejectedResignCanBeRetriedAndDisconnectNeverImplicitlyResigns() {
        Harness().use { h ->
            h.wire.emit("DraftSnapshot", 5, payload())
            h.session.resign()
            val request = JsonReader().parse(h.wire.sent.last()).getString("request_id")
            h.wire.emit("CommandResult", 5, """{"accepted":false,"code":"STALE_VERSION"}""", request=request)
            assertFalse(h.session.draftResignPending)
            assertTrue(h.session.canDraftChoose("ZEUS"))
            h.wire.failure("Connection closed (1006)")
            assertFalse(h.session.resign())
            val count = h.wire.sent.count { JsonReader().parse(it).getString("type") == "Resign" }
            h.session.close()
            assertEquals(count, h.wire.sent.count { JsonReader().parse(it).getString("type") == "Resign" })
        }
    }

    @Test fun terminalCancellationCannotBeOverwrittenByLateReceiptsSnapshotsOrReconnect() {
        Harness().use { h ->
            h.wire.emit("DraftSnapshot", 8, payload())
            h.wire.emit("MatchCancelled", 9, """{"reason":"RECONNECT_TIMEOUT","player_side":"BLACK"}""")
            val terminal = h.session.status
            assertEquals("RECONNECT_TIMEOUT", h.session.draftCancellation!!.reason)
            assertEquals(OnlineSide.BLACK, h.session.draftCancellation!!.playerSide)
            h.wire.emit("CommandResult", 9, """{"accepted":true,"code":"MATCH_CANCELLED"}""")
            h.wire.emit("MatchStarted", 10, """{"side":"WHITE","rules_scope":"draft-v1"}""")
            h.wire.emit("Snapshot", 1, game)
            h.wire.emit("DraftSnapshot", 10, payload())
            h.session.connect()
            assertEquals(1, h.transports.size)
            assertEquals(terminal, h.session.status)
            assertEquals(OnlineMatchPhase.CANCELLED, h.session.matchPhase)
            assertNull(h.session.state)
            assertFalse(h.session.banHero("ZEUS"))
        }
    }

    @Test fun presencePausesWithoutChangingRevisionAndResumeAllowsChoiceDuringReserve() {
        Harness().use { h ->
            h.wire.emit("DraftSnapshot", 8, payload(clock=0))
            val before = h.session.draftState
            h.wire.emit("DraftPresence", 8, """{"player_side":"BLACK","connected":false,"reconnect_remaining_ms":45000}""")
            assertSame(before, h.session.draftState)
            assertEquals(45000L, h.session.draftPresence[OnlineSide.BLACK]!!.reconnectRemainingMs)
            assertTrue(h.session.draftPaused)
            assertFalse(h.session.banHero("ZEUS"))
            h.wire.emit("DraftPresence", 8, """{"player_side":"BLACK","connected":true,"reconnect_remaining_ms":null}""", match="other")
            assertFalse(h.session.draftPresence[OnlineSide.BLACK]!!.connected)
            h.wire.emit("DraftPresence", 8, """{"player_side":"BLACK","connected":true,"reconnect_remaining_ms":null}""")
            assertTrue(h.session.draftPresence[OnlineSide.BLACK]!!.connected)
            assertNull(h.session.draftPresence[OnlineSide.BLACK]!!.reconnectRemainingMs)
            assertFalse(h.session.draftPaused)
            assertTrue(h.session.banHero("ZEUS"))
        }
    }

    @Test fun missingPresenceAndOwnReconnectStayPausedUntilBothSidesAreConfirmed() {
        Harness(initialPresence = false).use { h ->
            h.wire.emit("DraftSnapshot", 8, payload())
            assertTrue(h.session.draftPaused)
            assertFalse(h.session.canDraftChoose("ZEUS"))
            h.online(); assertTrue(h.session.draftPaused)
            h.online("BLACK"); assertFalse(h.session.draftPaused)
            assertTrue(h.session.canDraftChoose("ZEUS"))
            h.wire.failure("Connection closed (1006)")
            assertTrue(h.session.draftPaused)
            h.session.connect(); h.wire.emit("Authenticated", match=null)
            h.wire.emit("DraftSnapshot", 8, payload())
            assertTrue(h.session.draftPresence.isEmpty())
            assertTrue(h.session.draftPaused)
            assertFalse(h.session.canDraftChoose("ZEUS"))
            h.online("BLACK"); assertTrue(h.session.draftPaused)
            h.online(); assertFalse(h.session.draftPaused)
            assertTrue(h.session.canDraftChoose("ZEUS"))
        }
    }

    @Test fun allDraftCommandsAreBlockedWhilePausedButResignRemainsAvailable() {
        for (kind in listOf("BAN", "PICK")) Harness().use { h ->
            h.wire.emit("DraftSnapshot", 8, payload().replace("\"kind\":\"BAN\"", "\"kind\":\"$kind\""))
            assertTrue(h.session.canDraftChoose("ZEUS"))
            h.wire.emit("DraftPresence", 8, """{"player_side":"BLACK","connected":false,"reconnect_remaining_ms":45000}""")
            val sent = h.wire.sent.size
            assertFalse(h.session.canDraftChoose("ZEUS"))
            assertFalse(h.session.banHero("ZEUS")); assertFalse(h.session.pickHero("ZEUS"))
            assertEquals(sent, h.wire.sent.size)
            assertTrue(h.session.resign())
        }
        Harness().use { h ->
            h.wire.emit("DraftSnapshot", 9, payload("PREPARATION"))
            h.wire.emit("DraftPresence", 9, """{"player_side":"WHITE","connected":false,"reconnect_remaining_ms":45000}""")
            assertFalse(h.session.placeHero("ZEUS", OnlineSquare(0, 7)))
            assertFalse(h.session.clearHeroPlacement("ZEUS"))
            h.online()
            assertTrue(h.session.placeHero("ZEUS", OnlineSquare(0, 7)))
            assertTrue(h.session.clearHeroPlacement("ZEUS"))
        }
    }

    @Test fun draftErrorsSurviveClockOnlyTicksAndMatchingGenericErrorReleasesResignPending() {
        Harness().use { h ->
            h.wire.emit("DraftSnapshot", 8, payload())
            h.wire.emit("CommandResult", 8, """{"accepted":false,"code":"DRAFT_PAUSED"}""")
            assertEquals("Отклонено: DRAFT_PAUSED", h.session.draftError)
            h.wire.emit("DraftSnapshot", 8, payload(clock=19000))
            assertEquals("Отклонено: DRAFT_PAUSED", h.session.draftError)
            assertTrue(h.session.resign())
            assertNull(h.session.draftError)
            val request = JsonReader().parse(h.wire.sent.last()).getString("request_id")
            h.wire.emit("Error", 8, """{"code":"UNRELATED"}""", request="unrelated")
            assertTrue(h.session.draftResignPending)
            h.wire.emit("Error", 8, """{"code":"MATCH_NOT_STARTED"}""", request=request)
            assertFalse(h.session.draftResignPending)
            assertEquals("Ошибка игры: MATCH_NOT_STARTED", h.session.draftError)
            h.wire.emit("DraftSnapshot", 8, payload())
            assertNotNull(h.session.draftError)
            assertTrue(h.session.resign())
            h.wire.emit("Error", 8, """{"code":"DRAFT_PAUSED"}""")
            assertFalse(h.session.draftResignPending)
            h.wire.emit("DraftSnapshot", 9, payload())
            assertNull(h.session.draftError)
        }
    }

    @Test fun freshPresenceAfterReconnectDoesNotUnlockRetainedDraftBeforeFreshSnapshot() {
        Harness().use { h ->
            h.wire.emit("DraftSnapshot", 8, payload())
            assertFalse(h.session.draftPaused)
            h.session.connect(); h.wire.emit("Authenticated", match=null)
            h.online(); h.online("BLACK")
            assertTrue(h.session.draftPaused)
            assertFalse(h.session.canDraftChoose("ZEUS"))
            h.wire.emit("DraftSnapshot", 7, payload())
            assertTrue(h.session.draftPaused)
            h.wire.emit("DraftSnapshot", 8, payload())
            assertFalse(h.session.draftPaused)
            assertTrue(h.session.canDraftChoose("ZEUS"))
        }
    }

}
