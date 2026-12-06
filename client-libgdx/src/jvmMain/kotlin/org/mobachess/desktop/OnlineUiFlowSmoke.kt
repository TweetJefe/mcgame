package org.mobachess.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import org.mobachess.match.state.OnlineDraftActionKind
import org.mobachess.match.state.OnlineDraftPhase
import org.mobachess.screen.AccountHistoryScreen
import org.mobachess.screen.OnlineDraftScreen
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.account.AccountSession
import org.mobachess.session.online.OnlineCompletionStatus
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.platform.PlatformAccountApi
import java.nio.file.Path
import java.util.concurrent.CompletableFuture

/** Только явный smoke-режим: настоящие HTTPS/WSS, настоящий UI и два изолированных аккаунта. */
class OnlineUiFlowSmoke(private val navigation: ScreenNavigation, private val accountA: AccountSession) : AutoCloseable {
    private val accountB = AccountSession(PlatformAccountApi(accountA.backendUrl))
    private val accounts = AccountRecoveryUiFlow(accountA.backendUrl) { capture("sessions") }
    private val friends = FriendsUiFlow(accountA, accountB, ::capture)
    private var secondRegistered = false
    private val started = System.nanoTime()
    private val prefix = Path.of(System.getProperty("mobachess.onlineFlowCapture", "build/reports/online-ui")).toAbsolutePath().toString()
    private var a: OnlineGameSession? = null
    private var b: OnlineGameSession? = null
    private var phase = "accounts"
    private var failure = false
    private var phaseFrames = 0
    private var selectionCaptured = false
    private var preparationCaptured = false
    private val pending = mutableMapOf<OnlineGameSession, Long>()
    private var matchId: String? = null

    fun start() {
        accountB.register(accounts.secondUsername, accounts.secondPassword, remember = false).whenComplete { _, error ->
            Gdx.app.postRunnable {
                if (error != null) failure = true
                else {
                    accountB.acknowledgeRecoveryKey()
                    secondRegistered = true
                }
            }
        }
    }

    fun update(screen: Screen?) {
        check(!failure && (System.nanoTime() - started) < 140_000_000_000L) {
            "Online UI flow failed during " + when (phase) {
                "accounts" -> accounts.waitingFor
                "friends", "remove" -> friends.waitingFor
                else -> phase
            }
        }
        phaseFrames++
        if (phase == "accounts") {
            if (accounts.advance(screen) && secondRegistered) {
                check(accountA.identity?.username == accounts.username)
                advance("friends")
            }
            return
        }
        if (phase == "friends") {
            val invite = friends.join(screen) ?: return
            b = OnlineGameSession(dispatch = { Gdx.app.postRunnable(it) }, ticketSupplier = { accountB.inviteTicket(invite) },
                resumeTicketSupplier = accountB::ticket).also { it.connect() }
            advance("enter")
            return
        }
        if (phase == "enter") {
            if (screen is OnlineDraftScreen) { a = screen.session; advance("draft") }
            return
        }
        val first = a ?: return
        val second = b ?: return
        when (phase) {
            "draft" -> {
                val draft = first.draftState ?: return
                if (draft.phase == OnlineDraftPhase.SELECTION) {
                    if (screen !is OnlineDraftScreen || phaseFrames < 8) return
                    if (!selectionCaptured) {
                        check(draft.order.size == 16)
                        capture("selection"); selectionCaptured = true
                    }
                    listOf(first, second).forEach { peer ->
                        val state = peer.draftState ?: return@forEach
                        if (state.phase != OnlineDraftPhase.SELECTION || pending[peer] == state.version) return@forEach
                        val hero = state.availableHeroes.firstOrNull(peer::canDraftChoose) ?: return@forEach
                        val accepted = if (state.expected?.kind == OnlineDraftActionKind.BAN) peer.banHero(hero) else peer.pickHero(hero)
                        if (accepted) pending[peer] = state.version
                    }
                } else if (draft.phase == OnlineDraftPhase.PREPARATION) {
                    check(selectionCaptured)
                    advance("preparation")
                }
            }
            "preparation" -> {
                val draft = first.draftState ?: return
                listOf(first, second).forEach { peer ->
                    val state = peer.draftState ?: return@forEach
                    if (state.phase != OnlineDraftPhase.PREPARATION || pending[peer] == state.version || state.assignments.any { it.side == state.viewerSide }) return@forEach
                    val hero = state.rosters[state.viewerSide].orEmpty().firstOrNull() ?: return@forEach
                    val target = state.placementTargets[hero].orEmpty().firstOrNull() ?: return@forEach
                    if (peer.placeHero(hero, target)) pending[peer] = state.version
                }
                if (!preparationCaptured && screen is OnlineDraftScreen && phaseFrames >= 8 && draft.assignments.any { it.side == draft.viewerSide }) {
                    capture("preparation"); preparationCaptured = true
                }
                if (first.state != null && second.state != null && screen is OnlineMatchScreen) {
                    check(preparationCaptured && draft.actions.size == 16)
                    matchId = first.currentMatchId
                    check(matchId != null && second.currentMatchId == matchId)
                    advance("match")
                }
            }
            "match" -> if (screen is OnlineMatchScreen && phaseFrames >= 8) {
                check(screen.session === first)
                capture("match")
                first.resign()
                advance("result")
            }
            "result" -> if (first.state?.outcome?.finished == true && phaseFrames >= 8) {
                capture("result")
                navigation.pendingResult(if (first.completionStatus == OnlineCompletionStatus.BACKEND_CONFIRMED) null else matchId)
                navigation.history()
                second.close()
                advance("history")
            }
            "history" -> if (screen is AccountHistoryScreen && accountA.matches.any { it.matchId == matchId } && accountA.stats?.matches == 1L && phaseFrames >= 8) {
                capture("history")
                val match = accountA.matches.single { it.matchId == matchId }
                check(match.players.map { it.playerId }.toSet() == setOf(accountA.identity!!.playerId, accountB.identity!!.playerId))
                navigation.friends()
                advance("remove")
            }
            "remove" -> if (friends.remove(screen)) {
                Gdx.files.absolute("$prefix.result.json").writeString("{\"status\":\"passed\",\"source\":\"real_https_wss\",\"match_id\":\"$matchId\",\"password_recovered_in_ui\":true,\"friend_presence_checked\":true,\"invited_pair_verified\":true,\"friend_removed\":true,\"draft_steps\":16,\"same_session_handoff\":true,\"history_confirmed\":true}\n", false, "UTF-8")
                advance("logout")
                CompletableFuture.allOf(accountA.logout(), accountB.logout()).whenComplete { _, error -> Gdx.app.postRunnable {
                    if (error != null) failure = true else {
                        println("ONLINE_ACCOUNT_UI_FLOW_SMOKE_PASSED: friends, presence, private match, 16 steps, result, history and removal")
                        Gdx.app.exit()
                    }
                } }
            }
        }
    }

    private fun advance(next: String) { phase = next; phaseFrames = 0 }
    private fun capture(name: String) {
        val image = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
        try { PixmapIO.writePNG(Gdx.files.absolute("$prefix.$name.png"), image, 6, true) } finally { image.dispose() }
    }
    override fun close() { a?.close(); b?.close(); accountB.close(); accounts.close() }
}
