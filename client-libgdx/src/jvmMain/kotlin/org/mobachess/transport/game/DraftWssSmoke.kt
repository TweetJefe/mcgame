package org.mobachess.transport.game

import org.mobachess.match.state.*
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Явный тестовый драйвер. Production-сессия не выбирает героев автоматически. */
fun main() {
    val url = System.getProperty("mobachess.serverUrl", "wss://localhost:8765/ws")
    class Peer(private val ticket: String) : AutoCloseable {
        val messages = LinkedBlockingQueue<GameServerMessage>()
        val errors = LinkedBlockingQueue<String>()
        private val retained = mutableListOf<GameServerMessage>()
        private var generation = 0
        private var client: GameWebSocketClient? = null
        lateinit var match: String
        lateinit var draft: ClientDraftState
        fun connect() {
            val attempt = ++generation
            client?.close(); messages.clear(); errors.clear(); retained.clear()
            val next = GameWebSocketClient({ if (attempt == generation) messages.offer(it) }, { if (attempt == generation) errors.offer(it) })
            client = next
            next.connect(url) { next.send(GameProtocol.encode("Authenticate", payload = mapOf("ticket" to ticket))) }
            await("Authenticated")
        }
        fun await(type: String, timeout: Long = 25, predicate: (GameServerMessage) -> Boolean = { true }): GameServerMessage {
            val old = retained.indexOfFirst { it.type == type && predicate(it) }
            if (old >= 0) return retained.removeAt(old)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeout)
            while (System.nanoTime() < deadline) {
                errors.poll()?.let { error(it) }
                val message = messages.poll(100, TimeUnit.MILLISECONDS) ?: continue
                if (message.type == "ProtocolError" || message.type == "Error") error(message.payload.toString())
                if (message.type == type && predicate(message)) return message
                retained.add(message)
            }
            error("Timeout awaiting $type for $ticket")
        }
        fun send(type: String, version: Long? = null, payload: Map<String, Any> = emptyMap(), id: String = UUID.randomUUID().toString()): String {
            client!!.send(GameProtocol.encode(type, id, if (::match.isInitialized) match else null, version, payload)); return id
        }
        fun receipt(id: String, accepted: Boolean = true): GameServerMessage {
            val result = await("CommandResult") { it.requestId == id }
            check(result.payload.getBoolean("accepted") == accepted) { result.payload.toString() }
            return result
        }
        fun snapshot(atLeast: Long = 1): ClientDraftState {
            val message = await("DraftSnapshot") { (it.version ?: 0) >= atLeast }
            val incoming = ClientDraftState.decode(requireNotNull(message.matchId), requireNotNull(message.version), message.payload)
            draft = ClientDraftReducer.apply(if (::draft.isInitialized) draft else null, incoming)
            check(draft.matchId == match)
            check(draft.expected?.side == draft.viewerSide || draft.availableHeroes.isEmpty())
            check(draft.placementTargets.keys.all { it in draft.rosters[draft.viewerSide].orEmpty() })
            return draft
        }
        fun resume() {
            val before = draft
            connect(); send("ResumeMatch", before.version)
            val after = snapshot(before.version)
            check(after.phase == before.phase && after.step == before.step && after.actions == before.actions && after.assignments == before.assignments)
        }
        override fun close() { generation++; client?.close() }
    }
    Peer("alice-local").use { a -> Peer("bob-local").use { b ->
        a.connect(); b.connect(); a.send("QueueJoin", payload = mapOf("mode" to "MOBA")); b.send("QueueJoin", payload = mapOf("mode" to "MOBA"))
        for (peer in listOf(a,b)) {
            val found = peer.await("MatchFound"); peer.match = requireNotNull(found.matchId)
            check(found.payload.getString("phase") == "SELECTION" && found.payload.getString("rules_scope") == "draft-v1")
            check(peer.snapshot().version == 1L)
        }
        check(a.match == b.match)
        val white = if (a.draft.viewerSide == OnlineSide.WHITE) a else b
        val black = if (white === a) b else a
        fun sync(revision: Long) { val da=a.snapshot(revision); val db=b.snapshot(revision); check(da.version==db.version && da.actions==db.actions && da.assignments==db.assignments) }
        val early = a.send("EndTurn", 1); check(a.receipt(early,false).payload.getString("code") == "MATCH_NOT_STARTED")
        a.resume()
        var duplicateTested = false
        while (a.draft.phase == OnlineDraftPhase.SELECTION) {
            val expected = requireNotNull(a.draft.expected)
            val peer = if (expected.side == OnlineSide.WHITE) white else black
            val before = peer.draft
            val hero = before.availableHeroes.first()
            val type = if (expected.kind == OnlineDraftActionKind.BAN) "DraftBan" else "DraftPick"
            val payload = DraftCommands.hero(hero)
            val id=peer.send(type,before.version,payload); peer.receipt(id); sync(before.version+1)
            check(peer.draft.actions.last().let { it.heroId==hero && it.kind==expected.kind && !it.automatic })
            if (!duplicateTested) {
                duplicateTested=true; val actions=peer.draft.actions
                peer.send(type,before.version,payload,id); peer.receipt(id); val duplicate=peer.snapshot(peer.draft.version)
                check(duplicate.actions==actions)
            }
        }
        check(a.draft.phase == OnlineDraftPhase.PREPARATION && a.draft.rosters.values.sumOf { it.size } == 10)
        val preparationStarted=System.nanoTime(); val preparationRemaining=a.draft.clocks.preparationMs
        b.resume()
        fun command(peer: Peer, type: String, payload: Map<String,Any>) {
            val before=peer.draft.version; val id=peer.send(type,before,payload); peer.receipt(id); sync(before+1)
        }
        for (peer in listOf(white,black)) for (hero in peer.draft.rosters.getValue(peer.draft.viewerSide)) {
            val occupied=peer.draft.assignments.map { it.square }.toSet()
            val target=peer.draft.placementTargets.getValue(hero).first { it !in occupied }
            command(peer,"PlaceHero",DraftCommands.placement(hero,target))
        }
        val pawns=white.draft.rosters.getValue(OnlineSide.WHITE).filter { id -> white.draft.catalog.single { it.id==id }.role=="PAWN" }
        check(pawns.size>=2)
        val occupied=white.draft.assignments.single { it.heroId==pawns.first() }.square
        val revision=white.draft.version; val assignments=white.draft.assignments
        val invalid=white.send("PlaceHero",revision,DraftCommands.placement(pawns[1],occupied))
        check(white.receipt(invalid,false).payload.getString("code")=="SQUARE_OCCUPIED")
        white.send("ResumeMatch",revision); check(white.snapshot(revision).assignments==assignments && white.draft.version==revision)
        val moving=white.draft.assignments.first { it.side==OnlineSide.WHITE }
        val another=white.draft.placementTargets.getValue(moving.heroId).first { to -> to!=moving.square && white.draft.assignments.none { it.square==to } }
        command(white,"PlaceHero",DraftCommands.placement(moving.heroId,another))
        command(white,"ClearHeroPlacement",DraftCommands.hero(moving.heroId))
        command(white,"PlaceHero",DraftCommands.placement(moving.heroId,moving.square))
        var finalDraftVersion=0L
        val states=mutableListOf<ClientGameState>()
        for (peer in listOf(a,b)) {
            val complete=peer.await("DraftSnapshot",35) { it.payload.getString("phase")=="COMPLETE" }
            check(complete.version!! > peer.draft.version)
            val started=peer.await("MatchStarted",35)
            check(started.payload.getString("rules_scope")=="draft-v1" && started.payload.getLong("draft_version")==complete.version)
            finalDraftVersion=complete.version!!
            val message=peer.await("Snapshot"); check(message.version==1L && message.matchId==peer.match)
            val state=ClientGameState.decode(peer.match,1,message.payload)
            check(state.pieces.size==32 && state.pieces.count { it.heroId != null && it.heroId!="NONE" }==10)
            states.add(state)
        }
        check(System.nanoTime()-preparationStarted >= TimeUnit.MILLISECONDS.toNanos((preparationRemaining-1000).coerceAtLeast(0)))
        val late=white.send("DraftPick",finalDraftVersion,DraftCommands.hero(white.draft.catalog.first().id))
        check(white.receipt(late,false).payload.getString("code")=="DRAFT_FINISHED")
        val game=states.single { it.viewerSide==OnlineSide.WHITE }
        var moved=false
        for (piece in game.pieces.filter { it.side==OnlineSide.WHITE }) {
            val request=white.send("GetTargets",game.version,mapOf("piece_id" to piece.id))
            val targets=white.await("Targets") { it.requestId==request }.payload.get("targets")
            if (targets.size==0) continue
            val target=targets.first()
            val move=white.send("MovePiece",1,mapOf("piece_id" to piece.id,"destination" to mapOf("row" to target.getInt("row"),"column" to target.getInt("column"))))
            white.receipt(move); val confirmed=white.await("Snapshot") { it.version==2L }
            check(confirmed.payload.getBoolean("move_used"))
            val end=white.send("EndTurn",2); white.receipt(end)
            val next=white.await("Snapshot") { it.version==3L }; check(next.payload.getString("active_side")=="BLACK")
            moved=true; break
        }
        check(moved)
        println("DRAFT_WSS_SMOKE_PASSED: manual bans/picks from server lists, duplicate receipt, selection/preparation resume, placement/reposition/clear/occupied rejection, real preparation timer, MatchStarted barrier, independent revisions, 32 pieces/10 heroes, real move/endTurn; draftVersion=$finalDraftVersion; gameVersion=3")
    } }
}
