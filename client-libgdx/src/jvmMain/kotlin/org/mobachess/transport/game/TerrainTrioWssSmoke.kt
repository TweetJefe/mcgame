package org.mobachess.transport.game

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSide
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Настоящий WSS: terrain trio demo, повторы CastAbility и восстановление без повторных эффектов. */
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
        fun board(state: ClientGameState) = state.pieces.map { it.copy(abilities = emptyList(), cooldown = 0, ultimateCharge = 0, resourcesVisible = true) }
        check(sa.pieces.size == 9 && board(sa) == board(sb)) { "Unexpected demo board: alice=${sa.pieces}; bob=${sb.pieces}" }
        a.visuals.accept(null, sa); b.visuals.accept(null, sb)
        val white = if (sa.viewerSide == OnlineSide.WHITE) a else b
        val black = if (white === a) b else a
        fun state(peer: Peer) = if (peer === a) sa else sb
        fun sync(after: Long) {
            val na = a.snapshot(after); val nb = b.snapshot(after)
            check(na.version == nb.version && na.economy.whiteHalves == nb.economy.whiteHalves && na.economy.blackHalves == nb.economy.blackHalves)
            TerrainTrioDemo.checkProjection(na); TerrainTrioDemo.checkProjection(nb)
            a.visuals.accept(sa, na); b.visuals.accept(sb, nb); sa = na; sb = nb
        }
        fun cast(peer: Peer, piece: Int, ability: String, target: org.mobachess.match.state.OnlineSquare?) {
            val before = state(peer)
            if (target != null) {
                peer.send("GetAbilityTargets", before, mapOf("piece_id" to piece, "ability_id" to ability))
                val targets = peer.await("AbilityTargets").payload.get("targets")
                check(targets.any { it.getInt("row") == target.row && it.getInt("column") == target.column })
            } else check(before.pieces.first { it.id == piece }.abilities.first { it.id == ability }.selection == "NONE")
            val payload = mutableMapOf<String, Any>("piece_id" to piece, "ability_id" to ability)
            target?.let { payload["target"] = mapOf("row" to it.row, "column" to it.column) }
            val request = UUID.randomUUID().toString()
            peer.send("CastAbility", before, payload, request); sync(before.version + 1)
            TerrainTrioDemo.checkCast(state(peer), ability)
            val count = peer.visuals.startedCount; val current = state(peer)
            peer.send("CastAbility", before, payload, request)
            peer.await("CommandResult") { it.requestId == request }
            val duplicate = peer.snapshot(current.version)
            check(duplicate.version == current.version && duplicate.pieces == current.pieces && duplicate.economy == current.economy && duplicate.lightning == current.lightning && duplicate.terrain == current.terrain)
            peer.visuals.accept(current, duplicate); check(peer.visuals.startedCount == count)
        }
        fun move(peer: Peer, piece: Int, row: Int, column: Int) {
            val before = state(peer)
            peer.send("GetTargets", before, mapOf("piece_id" to piece))
            check(peer.await("Targets").payload.get("targets").any { it.getInt("row") == row && it.getInt("column") == column })
            peer.send("MovePiece", before, mapOf("piece_id" to piece, "destination" to mapOf("row" to row, "column" to column)))
            sync(before.version + 1)
            val moved = state(peer); peer.send("EndTurn", moved); sync(moved.version + 1)
        }
        for (turn in 1..8) {
            val peer = if (turn % 2 == 1) white else black
            check(state(peer).turnNumber == turn)
            TerrainTrioDemo.casts[turn]?.let { cast(peer, it.piece, it.ability, it.target) }
            val planned = TerrainTrioDemo.moves.getValue(turn)
            move(peer, planned.piece, planned.target.row, planned.target.column)
        }
        check(sa.turnNumber == 9)
        val abilities = (sa.events + sb.events).filter { it.canonicalKind == "ABILITY_USED" }.map { it.abilityId }.toSet()
        check(abilities == TerrainTrioDemo.casts.values.map { it.ability }.toSet())
        check((sa.events + sb.events).any { it.effectType == "legacy.mine_trigger" })
        check((sa.events + sb.events).count { it.effectType == "legacy.bog_capture" } >= 2)
        TerrainTrioDemo.checkFinal(sa); TerrainTrioDemo.checkFinal(sb)
        val reactions = setOf("legacy.mine_trigger", "legacy.bog_capture", "legacy.blast_capture", "legacy.blast_death")
        for (peer in listOf(a, b)) {
            val expected = state(peer).events.filter { it.abilityId in abilities || it.effectType in reactions }.map { it.id }.toSet()
            check(peer.visuals.terrainActive.map { it.event.id }.toSet() == expected) { "Missing/extra recipient effects" }
            check(peer.visuals.startedCount == expected.size)
            check(peer.visuals.terrainActive.filter { it.event.effectType in reactions }.all { it.destination == it.event.to && it.cells.isEmpty() })
        }
        for (peer in listOf(a, b)) {
            val beforeResume = state(peer); val count = peer.visuals.startedCount
            val resumed = peer.resume(beforeResume); peer.visuals.accept(beforeResume, resumed)
            check(resumed.pieces == beforeResume.pieces && resumed.economy == beforeResume.economy && resumed.events == beforeResume.events && resumed.lightning == beforeResume.lightning && resumed.terrain == beforeResume.terrain &&
                !peer.visuals.busy && peer.visuals.startedCount == count)
        }
        println("TERRAIN_TRIO_WSS_SMOKE_PASSED: CLOUD, PLANT_MINE, INVISIBILITY, DETONATE, MUD, AMBUSH, mine and bog reactions, 8 turns, recipient privacy, duplicate CastAbility, ResumeMatch without replay; version=${sa.version}")
    } }
}
