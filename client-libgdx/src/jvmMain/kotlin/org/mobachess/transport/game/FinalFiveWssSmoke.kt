package org.mobachess.transport.game

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSide
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Настоящий WSS: final five demo, повторы CastAbility и восстановление без повторных эффектов. */
fun main() {
    val url = System.getProperty("mobachess.serverUrl", "wss://localhost:8765/ws")
    class Peer(private val ticket: String) : AutoCloseable {
        val messages = LinkedBlockingQueue<GameServerMessage>()
        val errors = LinkedBlockingQueue<String>()
        var client = GameWebSocketClient(messages::offer, errors::offer)
        val visuals = OnlineAbilityTimeline()
        val observedIds = mutableSetOf<Long>()
        fun observe(before: ClientGameState, after: ClientGameState) {
            visuals.accept(before, after)
            observedIds.addAll(visuals.terrainActive.map { it.event.id })
        }
        fun connect() { client.connect(url) { client.send(GameProtocol.encode("Authenticate", payload = mapOf("ticket" to ticket))) }; await("Authenticated") }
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
            client.send(GameProtocol.encode(type, id, state?.matchId, state?.version, payload))
        }
        fun resume(state: ClientGameState): ClientGameState {
            client.close(); messages.clear(); errors.clear(); visuals.reset()
            client = GameWebSocketClient(messages::offer, errors::offer); connect()
            send("ResumeMatch", state); return snapshot(state.version)
        }
        override fun close() = client.close()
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
            a.observe(sa, na); b.observe(sb, nb); sa = na; sb = nb
        }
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
            peer.send("CastAbility", before, payload, request); sync(before.version + 1)
            val count = peer.visuals.startedCount; val current = state(peer)
            check(current.events.any { it.canonicalKind == "ABILITY_USED" && it.abilityId == planned.ability && it.borrowed == planned.borrowed })
            peer.send("CastAbility", before, payload, request)
            peer.await("CommandResult") { it.requestId == request }
            val duplicate = peer.snapshot(current.version)
            check(duplicate.version == current.version && duplicate.pieces == current.pieces && duplicate.final == current.final && duplicate.events == current.events)
            peer.visuals.accept(current, duplicate); check(peer.visuals.startedCount == count)
        }
        fun move(peer: Peer, piece: Int, row: Int, column: Int) {
            val before = state(peer)
            peer.send("GetTargets", before, mapOf("piece_id" to piece))
            check(peer.await("Targets").payload.get("targets").any { it.getInt("row") == row && it.getInt("column") == column })
            peer.send("MovePiece", before, mapOf("piece_id" to piece, "destination" to mapOf("row" to row, "column" to column)))
            sync(before.version + 1)
        }
        for (turn in 1..13) {
            val peer = if (turn % 2 == 1) white else black
            check(state(peer).turnNumber == turn)
            if (turn == 9) FinalFiveDemo.moves.getValue(turn).let { move(peer, it.piece, it.target.row, it.target.column) }
            FinalFiveDemo.casts[turn]?.let { cast(peer, it) }
            if (turn == 6) { check(state(peer).turnNumber == 7); continue }
            if (turn != 9) FinalFiveDemo.moves.getValue(turn).let { move(peer, it.piece, it.target.row, it.target.column) }
            val moved = state(peer); peer.send("EndTurn", moved); sync(moved.version + 1)
        }
        check(sa.turnNumber == 15)
        val abilities = (sa.events + sb.events).filter { it.canonicalKind == "ABILITY_USED" }.map { it.abilityId }.toSet()
        check(abilities == FinalFiveDemo.casts.values.map { it.ability }.toSet())
        val union = (sa.events + sb.events).filter { it.canonicalKind == "ABILITY_USED" }
        check(union.filter { !it.borrowed }.mapNotNull { it.abilityId }.toSet() == org.mobachess.presentation.animation.OnlineFinalEvents.abilities)
        check(union.any { it.borrowed && it.abilityId == "sunwukong.shapeshift" })
        FinalFiveDemo.checkFinal(sa); FinalFiveDemo.checkFinal(sb)
        val reactions = org.mobachess.presentation.animation.OnlineFinalEvents.effects
        for (peer in listOf(a, b)) {
            val expected = FinalFiveDemo.expectedVisualIds(state(peer))
            check(peer.observedIds == expected) {
                "Missing ${expected - peer.observedIds}, extra ${peer.observedIds - expected}"
            }
            check(peer.visuals.startedCount == expected.size)
            check(peer.visuals.terrainActive.filter { it.event.effectType in reactions }.all { it.destination == it.event.to })
        }
        for (peer in listOf(a, b)) {
            val beforeResume = state(peer); val count = peer.visuals.startedCount
            val resumed = peer.resume(beforeResume); peer.visuals.accept(beforeResume, resumed)
            check(resumed.pieces == beforeResume.pieces && resumed.economy == beforeResume.economy && resumed.events == beforeResume.events && resumed.lightning == beforeResume.lightning && resumed.terrain == beforeResume.terrain && resumed.life == beforeResume.life && resumed.final == beforeResume.final &&
                !peer.visuals.busy && peer.visuals.startedCount == count)
        }
        println("FINAL_FIVE_WSS_SMOKE_PASSED: ten native abilities plus borrowed shapeshift, two-stage targets, illusion privacy, box, temporary forms, Samsara, dispel, time skip, 13 turns, recipient privacy, duplicate CastAbility, ResumeMatch without replay; version=${sa.version}")
    } }
}
