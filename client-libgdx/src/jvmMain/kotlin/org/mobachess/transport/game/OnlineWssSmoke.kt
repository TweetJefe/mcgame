package org.mobachess.transport.game

import org.mobachess.match.state.ClientGameState
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Интеграционный smoke без OpenGL; использует настоящий WSS и серверные снимки. */
fun main() {
    val url = System.getProperty("mobachess.serverUrl", "wss://localhost:8765/ws")
    class Peer(ticket: String) : AutoCloseable {
        val messages = LinkedBlockingQueue<GameServerMessage>()
        val errors = LinkedBlockingQueue<String>()
        val client = GameWebSocketClient(messages::offer, errors::offer)
        init { client.connect(url) { client.send(GameProtocol.encode("Authenticate", payload = mapOf("ticket" to ticket))) } }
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
        fun snapshot(after: Long = -1): ClientGameState {
            val message = await("Snapshot") { (it.version ?: -1) > after }
            return ClientGameState.decode(requireNotNull(message.matchId), requireNotNull(message.version), message.payload)
        }
        fun send(type: String, state: ClientGameState? = null, payload: Map<String, Any> = emptyMap()) {
            client.send(GameProtocol.encode(type, matchId = state?.matchId, expectedVersion = state?.version, payload = payload))
        }
        override fun close() = client.close()
    }
    Peer("alice-local").use { alice -> Peer("bob-local").use { bob ->
        alice.await("Authenticated"); bob.await("Authenticated")
        alice.send("QueueJoin", payload = mapOf("mode" to "MOBA")); bob.send("QueueJoin", payload = mapOf("mode" to "MOBA"))
        val a = alice.snapshot(); val b = bob.snapshot()
        fun board(state: ClientGameState) = state.pieces.map { it.copy(abilities = emptyList(), resourcesVisible = false, cooldown = 0, ultimateCharge = 0) }
        check(a.matchId == b.matchId && board(a) == board(b) && a.pieces.size == 32)
        val mover = if (a.viewerSide == a.activeSide) alice else bob
        val initial = if (mover === alice) a else b
        val pawn = initial.pieces.first { it.side == initial.viewerSide && it.body == "PAWN" }
        mover.send("GetTargets", initial, mapOf("piece_id" to pawn.id))
        val target = mover.await("Targets").payload.get("targets").first()
        val destination = mapOf("row" to target.getInt("row"), "column" to target.getInt("column"))
        mover.send("MovePiece", initial, mapOf("piece_id" to pawn.id, "destination" to destination))
        val movedA = alice.snapshot(a.version); val movedB = bob.snapshot(b.version)
        check(board(movedA) == board(movedB) && movedA.version == movedB.version)
        check(movedA.pieces.first { it.id == pawn.id }.position.row == destination["row"])
        mover.send("EndTurn", if (mover === alice) movedA else movedB)
        val endedA = alice.snapshot(movedA.version); val endedB = bob.snapshot(movedB.version)
        check(board(endedA) == board(endedB) && endedA.activeSide == endedB.activeSide && endedA.activeSide != initial.activeSide)
        println("WSS smoke passed: 2 authenticated clients, shared match, server targets, move, end turn; version=${endedA.version}")
    } }
}
