package org.mobachess.transport.game

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSide
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import java.util.UUID
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonWriter
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Два живых клиента удерживают подтверждённое состояние, пока внешний драйвер перезапускает Python. */
fun main() {
    val url = System.getProperty("mobachess.serverUrl", "wss://localhost:8765/ws")
    val directory = Path.of(requireNotNull(System.getProperty("mobachess.recoveryDirectory")) { "Pass -PrecoveryDirectory=<fresh absolute directory>" })
    require(directory.isAbsolute) { "Recovery directory must be absolute" }
    Files.createDirectories(directory)
    val readyFile=directory.resolve("ready.json")
    val resumeFile=directory.resolve("resume.signal")
    check(!Files.exists(readyFile) && !Files.exists(resumeFile)) { "Use a fresh signal directory" }
    val timeoutSeconds=System.getProperty("mobachess.recoveryTimeoutSeconds", "180").toLong()
    require(timeoutSeconds in 10..600)
    class Peer(private val ticket: String) : AutoCloseable {
        val messages = LinkedBlockingQueue<GameServerMessage>()
        val errors = LinkedBlockingQueue<String>()
        private var generation=0
        private var client: GameWebSocketClient? = null
        val visuals = OnlineAbilityTimeline()
        fun disconnect() { generation++; client?.close(); client=null }
        fun connect() {
            disconnect(); messages.clear(); errors.clear()
            val attempt=generation
            val next=GameWebSocketClient({ if (generation==attempt) messages.offer(it) }, { if (generation==attempt) errors.offer(it) })
            client=next
            next.connect(url) { next.send(GameProtocol.encode("Authenticate", payload=mapOf("ticket" to ticket))) }
            await("Authenticated")
        }
        fun await(type: String, predicate: (GameServerMessage) -> Boolean = { true }): GameServerMessage {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
            while (System.nanoTime() < deadline) {
                errors.poll()?.let { error(it) }
                val message = messages.poll(100, TimeUnit.MILLISECONDS) ?: continue
                if (message.type == "CommandResult" && !message.payload.getBoolean("accepted")) error(message.payload.toString())
                if (message.type == type && predicate(message)) return message
            }
            error("Timeout awaiting $type")
        }
        fun snapshot(atLeast: Long = 0): ClientGameState {
            val message = await("Snapshot") { (it.version ?: -1) >= atLeast }
            return ClientGameState.decode(requireNotNull(message.matchId), requireNotNull(message.version), message.payload)
        }
        fun send(type: String, state: ClientGameState? = null, payload: Map<String, Any> = emptyMap(), id: String = UUID.randomUUID().toString()) {
            client!!.send(GameProtocol.encode(type, id, state?.matchId, state?.version, payload))
        }
        fun resume(state: ClientGameState): ClientGameState {
            connect(); visuals.reset(); send("ResumeMatch", state)
            return snapshot(state.version)
        }
        override fun close() = disconnect()
    }
    Peer("alice-local").use { a -> Peer("bob-local").use { b ->
        a.connect(); b.connect(); a.send("QueueJoin", payload = mapOf("mode" to "MOBA")); b.send("QueueJoin", payload = mapOf("mode" to "MOBA"))
        var sa = a.snapshot(); var sb = b.snapshot()
        check(sa.pieces.size == 9 && sb.pieces.size == 9)
        a.visuals.accept(null, sa); b.visuals.accept(null, sb)
        val white = if (sa.viewerSide == OnlineSide.WHITE) a else b
        val black = if (white === a) b else a
        fun state(peer: Peer) = if (peer === a) sa else sb
        fun sync(after: Long) {
            val na = a.snapshot(after); val nb = b.snapshot(after)
            check(na.version == nb.version && na.economy.whiteHalves == nb.economy.whiteHalves && na.economy.blackHalves == nb.economy.blackHalves)
            FinalFiveDemo.checkProjection(na); FinalFiveDemo.checkProjection(nb)
            a.visuals.accept(sa, na); b.visuals.accept(sb, nb); sa = na; sb = nb
        }
        var savedRequest: String? = null
        var savedPayload: Map<String,Any> = emptyMap()
        var savedBefore: ClientGameState? = null
        var savedReceipt: String? = null
        fun cast(peer: Peer, planned: FinalFiveDemo.Cast) {
            val before = state(peer)
            val metadata = before.pieces.single { it.id == planned.piece }.abilities.single { it.id == planned.ability && it.borrowed == planned.borrowed }
            check(metadata.available)
            val payload = mutableMapOf<String, Any>("piece_id" to planned.piece, "ability_id" to planned.ability, "borrowed" to planned.borrowed)
            fun square(value: org.mobachess.match.state.OnlineSquare) = mapOf("row" to value.row, "column" to value.column)
            planned.target?.let { target ->
                peer.send("GetAbilityTargets", before, payload)
                val reply = peer.await("AbilityTargets").payload
                check(reply.getBoolean("borrowed", false) == planned.borrowed)
                check(reply.get("targets").any { it.getInt("row") == target.row && it.getInt("column") == target.column })
                payload["target"] = square(target)
            }
            planned.destination?.let { destination ->
                peer.send("GetAbilityTargets", before, payload)
                val reply = peer.await("AbilityTargets").payload
                check(reply.get("target").getInt("row") == planned.target!!.row)
                check(reply.get("destinations").any { it.getInt("row") == destination.row && it.getInt("column") == destination.column })
                payload["destination"] = square(destination)
            }
            val request = UUID.randomUUID().toString()
            peer.send("CastAbility", before, payload, request)
            val receipt=peer.await("CommandResult") { it.requestId==request }
            sync(before.version + 1)
            if (planned.ability=="ILLUSION") {
                savedRequest=request; savedPayload=java.util.Map.copyOf(payload); savedBefore=before
                savedReceipt=receipt.payload.prettyPrint(JsonWriter.OutputType.json, 0)
            }
            check(state(peer).events.any { it.canonicalKind=="ABILITY_USED" && it.abilityId==planned.ability && it.borrowed==planned.borrowed })
        }
        fun move(peer: Peer, piece: Int, row: Int, column: Int) {
            val before = state(peer)
            peer.send("GetTargets", before, mapOf("piece_id" to piece))
            check(peer.await("Targets").payload.get("targets").any { it.getInt("row") == row && it.getInt("column") == column })
            peer.send("MovePiece", before, mapOf("piece_id" to piece, "destination" to mapOf("row" to row, "column" to column)))
            sync(before.version + 1)
        }
        fun playTurn(turn:Int) {
            val peer=if(turn%2==1) white else black
            check(state(peer).turnNumber==turn)
            if(turn==9) FinalFiveDemo.moves.getValue(turn).let { move(peer,it.piece,it.target.row,it.target.column) }
            FinalFiveDemo.casts[turn]?.let { cast(peer,it) }
            if(turn==6) { check(state(peer).turnNumber==7); return }
            if(turn!=9) FinalFiveDemo.moves.getValue(turn).let { move(peer,it.piece,it.target.row,it.target.column) }
            val moved=state(peer); peer.send("EndTurn",moved); sync(moved.version+1)
        }
        for(turn in 1..5) playTurn(turn)
        // Обычное отключение клиентов не является паузой серверных часов.
        val ordinaryBefore=state(black)
        a.disconnect(); b.disconnect(); Thread.sleep(1500)
        val normalA=a.resume(sa); val normalB=b.resume(sb)
        OnlineRecoveryChecks.sameConfirmed(sa,normalA); OnlineRecoveryChecks.sameConfirmed(sb,normalB)
        val ordinaryAfter=if(black===a) normalA else normalB
        check(ordinaryBefore.clock.blackNs-ordinaryAfter.clock.blackNs >= TimeUnit.MILLISECONDS.toNanos(1100)) { "Disconnect paused running clocks" }
        sa=normalA; sb=normalB
        a.visuals.accept(null,sa); b.visuals.accept(null,sb)
        playTurn(6)
        val beforeA=sa; val beforeB=sb
        check(beforeA.turnNumber==7 && beforeA.phase=="ACTIVE" && !beforeA.outcome.finished)
        FinalFiveDemo.checkProjection(beforeA); FinalFiveDemo.checkProjection(beforeB)
        val readyNanos=System.nanoTime()
        val manifest=JsonReader().parse(GameProtocol.encode("RecoveryReady",requireNotNull(savedRequest),beforeA.matchId,
            payload=mapOf("ready_utc" to Instant.now().toString(),"game_setup" to "final_five_demo", "state_version" to beforeA.version,
                "turn_number" to beforeA.turnNumber,"requester_side" to "BLACK", "alice_side" to beforeA.viewerSide.name,
                "bob_side" to beforeB.viewerSide.name, "white_ns" to beforeA.clock.whiteNs, "black_ns" to beforeA.clock.blackNs)))
        manifest.addChild("state_version",com.badlogic.gdx.utils.JsonValue(beforeA.version))
        val temporaryReady=Files.createTempFile(directory,"ready-",".tmp")
        Files.writeString(temporaryReady,manifest.prettyPrint(JsonWriter.OutputType.json,0))
        Files.move(temporaryReady,readyFile,java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        println("RECOVERY_WSS_READY: directory=$directory; match=${beforeA.matchId}; version=${beforeA.version}; request=$savedRequest")
        val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(timeoutSeconds)
        while(!Files.exists(resumeFile)) {
            check(System.nanoTime()<deadline) { "Timed out waiting for $resumeFile" }
            Thread.sleep(100)
        }
        val downtimeMs=JsonReader().parse(Files.readString(resumeFile)).getLong("downtime_ms")
        require(downtimeMs>=1000) { "Measure actual stopped→ready downtime; require at least 1000ms" }
        sa=a.resume(beforeA); sb=b.resume(beforeB)
        val resumedNanos=System.nanoTime()
        OnlineRecoveryChecks.sameConfirmed(beforeA,sa); OnlineRecoveryChecks.sameConfirmed(beforeB,sb)
        OnlineRecoveryChecks.pausedClock(beforeA,sa,TimeUnit.NANOSECONDS.toMillis(resumedNanos-readyNanos),downtimeMs)
        OnlineRecoveryChecks.pausedClock(beforeB,sb,TimeUnit.NANOSECONDS.toMillis(resumedNanos-readyNanos),downtimeMs)
        a.visuals.accept(beforeA,sa); b.visuals.accept(beforeB,sb)
        check(!a.visuals.busy && !b.visuals.busy) { "Restart replayed old effects" }
        val beforeReplay=state(black)
        black.send("CastAbility",requireNotNull(savedBefore),savedPayload,requireNotNull(savedRequest))
        val duplicate=black.await("CommandResult") { it.requestId==savedRequest }
        check(duplicate.payload.prettyPrint(JsonWriter.OutputType.json,0)==savedReceipt) { "Recovery lost accepted receipt" }
        val repeated=black.snapshot(beforeReplay.version)
        OnlineRecoveryChecks.sameConfirmed(beforeReplay,repeated)
        check(repeated.version==beforeReplay.version && repeated.events==beforeReplay.events)
        if(black===a) sa=repeated else sb=repeated
        for(turn in 7..13) playTurn(turn)
        check(sa.turnNumber == 15)
        val abilities = (sa.events + sb.events).filter { it.canonicalKind == "ABILITY_USED" }.map { it.abilityId }.toSet()
        check(abilities == FinalFiveDemo.casts.values.map { it.ability }.toSet())
        val union = (sa.events + sb.events).filter { it.canonicalKind == "ABILITY_USED" }
        check(union.filter { !it.borrowed }.mapNotNull { it.abilityId }.toSet() == org.mobachess.presentation.animation.OnlineFinalEvents.abilities)
        check(union.any { it.borrowed && it.abilityId == "sunwukong.shapeshift" })
        FinalFiveDemo.checkFinal(sa); FinalFiveDemo.checkFinal(sb)
        // Новая production-сессия не знает match_id: сервер обнаруживает её активную комнату при Authenticate.
        a.close()
        val dispatch=LinkedBlockingQueue<() -> Unit>()
        org.mobachess.session.online.OnlineGameSession(url,"alice-local",{ dispatch.offer(it) }).use { fresh ->
            fresh.connect()
            val discoveryDeadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20)
            while(fresh.state==null && System.nanoTime()<discoveryDeadline) dispatch.poll(100,TimeUnit.MILLISECONDS)?.invoke()
            val discovered=requireNotNull(fresh.state) { "Fresh client failed active room discovery: ${fresh.status}" }
            check(fresh.connected && fresh.matchPhase==org.mobachess.session.online.OnlineMatchPhase.MATCH)
            OnlineRecoveryChecks.sameConfirmed(sa,discovered)
            check(!fresh.visuals.busy && fresh.visuals.startedCount==0) { "Fresh client replayed history" }
        }
        Files.writeString(directory.resolve("passed.json"), GameProtocol.encode("RecoveryPassed",matchId=sa.matchId,
            payload=mapOf("state_version" to sa.version,"turn_number" to sa.turnNumber,"saved_request_id" to requireNotNull(savedRequest),
                "downtime_ms" to downtimeMs,"fresh_session_discovery" to true,"alice_side" to sa.viewerSide.name,"bob_side" to sb.viewerSide.name)))
        println("RECOVERY_WSS_SMOKE_PASSED: real Python kill/restart gate, same match/sides/opaque identities/version/status, preserved clocks with explicit downtime pause, ordinary disconnect keeps clocks running, accepted receipt deduplication, no effect replay, fresh production session active-room discovery, continued through finalFive turn15; version=${sa.version}")
    } }
}
