package org.mobachess.transport.game

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSide
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Настоящий WSS: Ebisu demo, повторы CastAbility и восстановление без повторных эффектов. */
fun main() {
    val url = System.getProperty("mobachess.serverUrl", "wss://localhost:8765/ws")
    class Peer(private val ticket: String) : AutoCloseable {
        val messages = LinkedBlockingQueue<GameServerMessage>()
        val errors = LinkedBlockingQueue<String>()
        var client = GameWebSocketClient(messages::offer, errors::offer)
        val visuals = OnlineAbilityTimeline()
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
        fun board(state: ClientGameState) = state.pieces.map { it.copy(abilities = emptyList(), resourcesVisible = false, moveAvailable = false, cooldown = 0, ultimateCharge = 0) }
        check(sa.pieces.size == 5 && board(sa) == board(sb)) { "Unexpected demo board: alice=${sa.pieces}; bob=${sb.pieces}" }
        a.visuals.accept(null, sa); b.visuals.accept(null, sb)
        val white = if (sa.viewerSide == OnlineSide.WHITE) a else b
        val black = if (white === a) b else a
        fun state(peer: Peer) = if (peer === a) sa else sb
        fun sync(after: Long) {
            val na = a.snapshot(after); val nb = b.snapshot(after)
            check(na.version == nb.version && board(na) == board(nb) && na.events == nb.events && na.economy == nb.economy)
            a.visuals.accept(sa, na); b.visuals.accept(sb, nb); sa = na; sb = nb
        }
        fun cast(ability: String, row: Int, column: Int) {
            val before = state(white)
            white.send("GetAbilityTargets", before, mapOf("piece_id" to 2, "ability_id" to ability))
            val targets = white.await("AbilityTargets").payload.get("targets")
            check(targets.any { it.getInt("row") == row && it.getInt("column") == column })
            val payload = mapOf("piece_id" to 2, "ability_id" to ability, "target" to mapOf("row" to row, "column" to column))
            val request = UUID.randomUUID().toString()
            white.send("CastAbility", before, payload, request); sync(before.version + 1)
            val count = white.visuals.startedCount; val current = state(white)
            white.send("CastAbility", before, payload, request)
            white.await("CommandResult") { it.requestId == request }
            val duplicate = white.snapshot(current.version)
            check(duplicate.version == current.version && duplicate.pieces == current.pieces)
            white.visuals.accept(current, duplicate); check(white.visuals.startedCount == count)
        }
        fun move(peer: Peer, piece: Int, row: Int, column: Int) {
            val before = state(peer)
            peer.send("GetTargets", before, mapOf("piece_id" to piece))
            check(peer.await("Targets").payload.get("targets").any { it.getInt("row") == row && it.getInt("column") == column })
            peer.send("MovePiece", before, mapOf("piece_id" to piece, "destination" to mapOf("row" to row, "column" to column)))
            sync(before.version + 1)
            val moved = state(peer); peer.send("EndTurn", moved); sync(moved.version + 1)
        }
        cast("HOOK", 3, 5); check(sa.pieces.first { it.id == 4 }.position.column == 4)
        move(white, 2, 4, 3); move(black, 5, 6, 7)
        val beforeLuck = state(white)
        val luckPayload = mapOf("piece_id" to 2, "ability_id" to "EBISU_LUCK")
        val luckRequest = UUID.randomUUID().toString()
        white.send("CastAbility", beforeLuck, luckPayload, luckRequest); sync(beforeLuck.version + 1)
        val luckState = state(white)
        val outcome = luckState.events.single { it.effectType == "ebisu.luck" }.effectAttributes
        val reels = (0..2).map { outcome["reel_$it"] }
        val offer = requireNotNull(luckState.items.offer)
        check(reels == offer.items && reels.toSet().size == 3 && state(black).items.offer == null)
        check(sa.pieces.any { it.id == 3 } && sa.pieces.first { it.id == 2 }.storedPieceId == null)
        check(sa.pieces.first { it.id == 2 }.ultimateCharge == 0)
        white.send("CastAbility", beforeLuck, luckPayload, luckRequest)
        white.await("CommandResult") { it.requestId == luckRequest }
        val repeated = white.snapshot(luckState.version)
        check(repeated.version == luckState.version && repeated.pieces == luckState.pieces && repeated.items == luckState.items && repeated.events == luckState.events)
        white.visuals.accept(luckState, repeated); check(white.visuals.startedCount == 2)
        white.send("ResolveItemOffer", luckState, mapOf("piece_id" to offer.pieceId, "choice" to offer.items[1]))
        sync(luckState.version + 1)
        check(state(white).items.offer == null && state(white).items.inventory(2)?.slots?.first() == offer.items[1])
        move(white, 2, 5, 3); move(black, 5, 7, 7)
        check(sa.turnNumber == 5 && a.visuals.startedCount == 2 && b.visuals.startedCount == 2)
        val beforeResume = state(white); val count = white.visuals.startedCount
        val resumed = white.resume(beforeResume); white.visuals.accept(beforeResume, resumed)
        check(resumed.pieces == beforeResume.pieces && white.visuals.active.isEmpty() && white.visuals.startedCount == count)
        println("EBISU_WSS_SMOKE_PASSED: HOOK, EBISU_LUCK, moves, 4 turns, duplicate CastAbility, ResumeMatch without replay; version=${sa.version}")
    } }
}

