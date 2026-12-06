package org.mobachess.transport.platform

import com.badlogic.gdx.utils.JsonWriter
import org.mobachess.match.state.ClientDraftReducer
import org.mobachess.match.state.ClientDraftState
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineDraftActionKind
import org.mobachess.match.state.OnlineDraftPhase
import org.mobachess.match.state.OnlineSide
import org.mobachess.session.account.AccountSession
import org.mobachess.transport.game.DraftCommands
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.GameWebSocketClient
import java.io.StringWriter
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Изолированный acceptance-драйвер: два новых аккаунта, реальные HTTP и WSS, без игровых правил на клиенте. */
fun main() {
    val backend = System.getProperty("mobachess.backendUrl", "https://localhost:8443")
    fun <T> wait(future: CompletableFuture<T>): T = future.get(30, TimeUnit.SECONDS)
    val suffix = UUID.randomUUID().toString().replace("-", "").take(15)
    val random = ByteArray(24).also { SecureRandom().nextBytes(it) }
    val password = Base64.getUrlEncoder().withoutPadding().encodeToString(random)

    class Peer(val account: AccountSession) : AutoCloseable {
        private val messages = LinkedBlockingQueue<GameServerMessage>()
        private val errors = LinkedBlockingQueue<String>()
        private val retained = mutableListOf<GameServerMessage>()
        @Volatile private var generation = 0
        private var client: GameWebSocketClient? = null
        var admissions = 0; private set
        lateinit var match: String
        lateinit var draft: ClientDraftState

        fun connect(): GameServerMessage {
            val fresh = wait(account.ticket())
            check(fresh.playerId == account.identity!!.playerId) { "Admission identity mismatch" }
            admissions++
            val attempt = ++generation
            client?.close(); messages.clear(); errors.clear(); retained.clear()
            val next = GameWebSocketClient({ if (generation == attempt) messages.offer(it) },
                { if (generation == attempt) errors.offer("Game transport unavailable") })
            client = next
            next.connect(fresh.serverUrl) { next.send(GameProtocol.encode("Authenticate", payload = mapOf("ticket" to fresh.ticket))) }
            return await("Authenticated")
        }

        fun await(type: String, timeout: Long = 30, predicate: (GameServerMessage) -> Boolean = { true }): GameServerMessage {
            val existing = retained.indexOfFirst { it.type == type && predicate(it) }
            if (existing >= 0) return retained.removeAt(existing)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeout)
            while (System.nanoTime() < deadline) {
                errors.poll()?.let { error(it) }
                val message = messages.poll(100, TimeUnit.MILLISECONDS) ?: continue
                check(message.type !in setOf("ProtocolError", "Error")) { "Game protocol rejected a smoke command" }
                if (message.type == type && predicate(message)) return message
                retained.add(message)
                check(retained.size <= 2000) { "Unexpected game message volume" }
            }
            error("Timeout awaiting $type")
        }

        fun send(type: String, version: Long? = null, payload: Map<String, Any> = emptyMap()): String {
            val id = UUID.randomUUID().toString()
            client!!.send(GameProtocol.encode(type, id, if (::match.isInitialized) match else null, version, payload))
            return id
        }

        fun receipt(id: String) {
            val result = await("CommandResult") { it.requestId == id }
            check(result.payload.getBoolean("accepted")) { "Game command rejected" }
        }

        fun draftSnapshot(atLeast: Long = 1): ClientDraftState {
            val message = await("DraftSnapshot") { (it.version ?: 0) >= atLeast }
            val incoming = ClientDraftState.decode(requireNotNull(message.matchId), requireNotNull(message.version), message.payload)
            draft = ClientDraftReducer.apply(if (::draft.isInitialized) draft else null, incoming)
            check(draft.matchId == match)
            return draft
        }

        fun resumeDraft() {
            val before = draft
            val authenticated = connect()
            check(authenticated.payload.getString("active_match_id") == match)
            send("ResumeMatch", before.version)
            val resumed = draftSnapshot(before.version)
            check(resumed.phase == before.phase && resumed.actions == before.actions && resumed.assignments == before.assignments)
        }

        override fun close() { generation++; client?.close() }
    }

    AccountSession(PlatformAccountApi(backend), { it() }).use { accountA -> AccountSession(PlatformAccountApi(backend), { it() }).use { accountB ->
        val accounts = listOf(accountA, accountB)
        val usernames = listOf("smoke_a_$suffix", "smoke_b_$suffix")
        for ((account, name) in accounts.zip(usernames)) {
            val registered = wait(account.register(name, password))
            wait(account.logout()); check(account.identity == null)
            val loggedIn = wait(account.login(name, password))
            check(loggedIn.playerId == registered.playerId)
            check(wait(account.profile()) == loggedIn)
            check(wait(account.loadStats()).matches == 0L)
            check(wait(account.loadHistory()).isEmpty())
        }
        check(accountA.identity!!.playerId != accountB.identity!!.playerId)
        Peer(accountA).use { a -> Peer(accountB).use { b ->
            a.connect(); b.connect()
            a.receipt(a.send("QueueJoin", payload = mapOf("mode" to "MOBA")))
            b.receipt(b.send("QueueJoin", payload = mapOf("mode" to "MOBA")))
            for (peer in listOf(a, b)) {
                peer.match = requireNotNull(peer.await("MatchFound").matchId)
                check(peer.draftSnapshot().phase == OnlineDraftPhase.SELECTION)
            }
            check(a.match == b.match)
            val white = if (a.draft.viewerSide == OnlineSide.WHITE) a else b
            val black = if (white === a) b else a
            fun sync(version: Long) {
                val first = a.draftSnapshot(version); val second = b.draftSnapshot(version)
                check(first.version == second.version && first.actions == second.actions && first.assignments == second.assignments)
            }
            a.resumeDraft()
            while (a.draft.phase == OnlineDraftPhase.SELECTION) {
                val expected = requireNotNull(a.draft.expected)
                val actor = if (expected.side == OnlineSide.WHITE) white else black
                val before = actor.draft.version
                val hero = actor.draft.availableHeroes.first()
                val type = if (expected.kind == OnlineDraftActionKind.BAN) "DraftBan" else "DraftPick"
                actor.receipt(actor.send(type, before, DraftCommands.hero(hero)))
                sync(before + 1)
            }
            check(a.draft.actions.size == 16 && a.draft.actions.none { it.automatic })
            check(a.draft.phase == OnlineDraftPhase.PREPARATION)
            for (actor in listOf(white, black)) {
                for (hero in actor.draft.rosters.getValue(actor.draft.viewerSide)) {
                    val occupied = actor.draft.assignments.map { it.square }.toSet()
                    val target = actor.draft.placementTargets.getValue(hero).first { it !in occupied }
                    val before = actor.draft.version
                    actor.receipt(actor.send("PlaceHero", before, DraftCommands.placement(hero, target)))
                    sync(before + 1)
                }
            }
            check(a.draft.assignments.size == 10)
            val states = mutableMapOf<Peer, ClientGameState>()
            for (actor in listOf(a, b)) {
                val complete = actor.await("DraftSnapshot", 120) { it.payload.getString("phase") == "COMPLETE" }
                val start = actor.await("MatchStarted")
                check(start.payload.getLong("draft_version") == complete.version)
                val snapshot = actor.await("Snapshot")
                states[actor] = ClientGameState.decode(actor.match, requireNotNull(snapshot.version), snapshot.payload)
                check(states.getValue(actor).pieces.size == 32)
            }
            val before = states.getValue(black)
            val authenticated = black.connect()
            check(authenticated.payload.getString("active_match_id") == black.match)
            black.send("ResumeMatch", before.version)
            val restored = black.await("Snapshot")
            val resumed = ClientGameState.decode(black.match, requireNotNull(restored.version), restored.payload)
            check(resumed.version == before.version && resumed.pieces == before.pieces && !resumed.outcome.finished)
            black.receipt(black.send("Resign", resumed.version))
            for (actor in listOf(a, b)) {
                val final = actor.await("Snapshot") { it.payload.get("outcome").getBoolean("finished", false) }
                check(final.payload.get("outcome").getString("winner") == "WHITE")
                check(final.payload.get("outcome").getString("reason") == "RESIGNATION")
            }

            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60)
            var histories: List<List<AccountMatch>> = emptyList()
            while (System.nanoTime() < deadline) {
                histories = accounts.map { wait(it.loadHistory()) }
                if (histories.all { rows -> rows.any { it.matchId == a.match } }) break
                Thread.sleep(250)
            }
            check(histories.size == 2 && histories.all { rows -> rows.count { it.matchId == a.match } == 1 }) { "Result not confirmed by platform history" }
            val stats = accounts.map { wait(it.loadStats()) }
            check(stats.all { it.matches == 1L && it.draws == 0L })
            check(stats.sumOf { it.wins } == 1L && stats.sumOf { it.losses } == 1L)
            for ((account, rows) in accounts.zip(histories)) {
                val match = rows.single { it.matchId == a.match }
                val participant = match.players.single { it.playerId == account.identity!!.playerId }
                check(participant.outcome == if (participant.side == "WHITE") "WIN" else "LOSS")
                check(match.winner == "WHITE" && match.reason == "RESIGNATION")
            }
            // Повторное чтение подтверждает, что обычное resume не создало второй итог.
            check(accounts.map { wait(it.loadStats()).matches } == listOf(1L, 1L))
            val output = StringWriter()
            JsonWriter(output).apply {
                setOutputType(JsonWriter.OutputType.json)
                `object`().set("status", "FULL_ACCOUNT_WSS_SMOKE_PASSED").set("match_id", a.match)
                    .set("player_a", accountA.identity!!.playerId).set("player_b", accountB.identity!!.playerId)
                    .set("draft_actions", 16).set("placements", 10).set("fresh_tickets", a.admissions + b.admissions)
                    .set("backend_confirmed", true).set("matches_each", 1).pop(); close()
            }
            val report = output.toString()
            System.getProperty("mobachess.smokeResult")?.let { destination ->
                val path = Path.of(destination).toAbsolutePath()
                path.parent?.let(Files::createDirectories)
                Files.writeString(path, report + System.lineSeparator())
            }
            println(report)
        } }
        accounts.forEach { wait(it.logout()) }
    } }
}
