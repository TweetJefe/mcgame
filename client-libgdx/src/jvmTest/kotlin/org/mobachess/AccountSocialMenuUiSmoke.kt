package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.graphics.glutils.HdpiMode
import com.badlogic.gdx.graphics.glutils.HdpiUtils
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.auth.AccountScreen
import org.mobachess.screen.AccountHistoryScreen
import org.mobachess.screen.FriendsFeed
import org.mobachess.screen.FriendsScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.screen.SimpleScreen
import org.mobachess.session.GameSession
import org.mobachess.session.account.AccountSession
import org.mobachess.transport.platform.PlatformAccountApi
import org.mobachess.transport.platform.PlatformHttpTransport
import org.mobachess.transport.platform.PlatformResponse
import java.net.URI
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture

/** Сетевые ответы подменены: настоящие экраны, действия и асинхронные состояния без внешнего сервера. */
object AccountSocialMenuUiSmoke {
    private val now = Instant.parse("2026-12-10T12:00:00Z")
    private val longName = "ABCDEFGHIJKLMNOPQRSTUVWXYZ_12345"
    private fun id(number: Int) = UUID(0, number.toLong()).toString()
    private data class Call(val method: String, val uri: URI, val response: CompletableFuture<PlatformResponse>)
    private class Wire : PlatformHttpTransport {
        val pending = mutableListOf<Call>()
        val completed = mutableListOf<String>()
        override fun request(method: String, uri: URI, bearer: String?, body: String?): CompletableFuture<PlatformResponse> {
            if (uri.path == "/v1/auth/login") return CompletableFuture.completedFuture(PlatformResponse(200, """
                {"access_token":"fake-access","refresh_token":"fake-refresh","expires_in":900,
                 "refresh_expires_at":"2027-01-01T12:00:00Z","session_id":"${id(100)}","player_id":"${id(101)}","username":"$longName"}
            """))
            return CompletableFuture<PlatformResponse>().also { pending.add(Call(method, uri, it)) }
        }
        fun reply(path: String, body: String, status: Int = 200) {
            val call = pending.firstOrNull { it.uri.path == path } ?: error("No pending $path: ${pending.map { it.uri }}")
            pending.remove(call)
            completed.add("${call.method} ${call.uri}")
            call.response.complete(PlatformResponse(status, body))
        }
    }
    private class Navigation : ScreenNavigation {
        val calls = mutableListOf<String>()
        override fun menu() { calls.add("menu") }
        override fun heroes() {}
        override fun sandbox() {}
        override fun localMatch() {}
        override fun match(session: GameSession) {}
        override fun play() { calls.add("play") }
        override fun sessions() { calls.add("sessions") }
        override fun friends() { calls.add("friends") }
        override fun history() { calls.add("history") }
        override fun historyFromProfile() { calls.add("history-profile") }
        override fun account() { calls.add("account") }
        override fun logout() { calls.add("logout") }
        override fun serverAddress() { calls.add("server") }
        override fun invitedMatch(inviteId: String) { calls.add("join:$inviteId") }
    }

    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            lateinit var assets: GameAssets
            lateinit var account: AccountSession
            lateinit var wire: Wire
            val nav = Navigation()
            val steps = ArrayDeque<() -> Unit>()
            var current: SimpleScreen? = null
            var feed: FriendsFeed? = null
            fun step(work: () -> Unit) { steps.add(work) }
            fun open(screen: SimpleScreen) {
                current?.dispose()
                current = screen
                screen.resize(1600, 900); screen.show(); screen.render(.05f)
            }
            override fun create() {
                assets = GameAssets()
                wire = Wire()
                account = AccountSession(PlatformAccountApi("https://example.test", wire) { now }, { it() }, { now }, { null })
                account.login(longName, "fake-password").join()
                profileSteps()
                friendsSteps()
                historySteps()
            }
            override fun render() {
                try {
                    current?.render(.05f)
                    steps.removeFirstOrNull()?.invoke() ?: Gdx.app.exit()
                } catch (error: Throwable) { failure = error; Gdx.app.exit() }
            }
            private fun profileSteps() {
                step {
                    open(AccountScreen(assets, nav, account, playtestMode = true))
                    assertEquals(longName, actor<Label>("account-profile-name").text.toString())
                    assertNull(current!!.stage.root.findActor<Actor>("server-change"))
                    open(AccountScreen(assets, nav, account))
                    assertEquals(longName, actor<Label>("account-profile-name").text.toString())
                    assertTrue(actor<Actor>("account-storage-warning").isVisible)
                    capture("profile")
                    for (id in listOf("account-play", "account-history", "account-sessions", "account-friends", "server-change")) click(id)
                    assertEquals(listOf("play", "history-profile", "sessions", "friends", "server"), nav.calls)
                    click("account-rotate")
                    assertTrue(actor<TextField>("account-password").isPasswordMode)
                    click("back")
                    assertNotNull(actor<Actor>("account-profile-name"))
                    capture("profile-compact", 1280, 720)
                    capture("profile-tall", 1200, 900)
                    capture("profile-wide", 1920, 900)
                    click("account-logout"); assertEquals("logout", nav.calls.last())
                    click("back"); assertEquals("menu", nav.calls.last())
                }
            }
            private fun friendsSteps() {
                step {
                    feed = FriendsFeed(account)
                    open(FriendsScreen(assets, nav, account, feed!!, true))
                    capture("friends-loading")
                    assertTrue(actor<TextButton>("friends-refresh").isDisabled)
                    wire.reply("/v1/social", social())
                }
                step {
                    assertEquals("Друзья (6)", actor<TextButton>("friends-list").text.toString())
                    assertFalse(actor<TextButton>("friend-invite-${id(1)}").isDisabled)
                    capture("friends")
                    capture("friends-compact", 1280, 720)
                    capture("friends-tall", 1200, 900)
                    capture("friends-wide", 1920, 900)
                    click("friends-next")
                    assertNotNull(actor<Actor>("friend-invite-${id(6)}"))
                    click("friends-prev")
                    click("friend-remove-${id(1)}")
                    capture("friends-confirm-remove")
                    click("friend-cancel-remove")
                    actor<TextField>("friend-username").text = "?"
                    click("friend-add")
                    assertTrue(actor<Label>("friends-status").text.contains("3–32"))
                    assertTrue(wire.pending.isEmpty())
                    click("friends-requests")
                    assertNotNull(actor<Actor>("friend-accept-${id(20)}"))
                    assertNotNull(actor<Actor>("friend-dismiss-${id(21)}"))
                    capture("friends-requests")
                    click("friends-invites")
                    assertNotNull(actor<Actor>("match-accept-${id(30)}"))
                    assertNotNull(actor<Actor>("match-join-${id(31)}"))
                    capture("friends-invites")
                    click("friends-list")
                    click("friend-invite-${id(1)}")
                    assertTrue(actor<TextButton>("friend-add").isDisabled)
                    assertTrue(actor<TextButton>("friends-invites").isDisabled)
                    capture("friends-busy")
                    wire.reply("/v1/social/match-invites", "{}", 204)
                }
                step {
                    assertTrue(actor<TextButton>("friend-add").isDisabled)
                    wire.reply("/v1/social", social())
                }
                step {
                    assertFalse(actor<TextButton>("friend-add").isDisabled)
                    click("match-join-${id(31)}")
                    assertEquals("join:${id(31)}", nav.calls.last())
                    feed!!.close()
                    feed = FriendsFeed(account)
                    open(FriendsScreen(assets, nav, account, feed!!, false))
                    wire.reply("/v1/social", "{}", 503)
                }
                step {
                    assertTrue(actor<Label>("friends-status").text.isNotBlank())
                    capture("friends-error")
                    click("friends-refresh")
                    current!!.render(.05f)
                    wire.reply("/v1/social", """{"friends":[],"friend_requests":[],"match_invites":[]}""")
                }
                step {
                    capture("friends-empty")
                    assertEquals("Друзья", actor<TextButton>("friends-list").text.toString())
                    click("back"); assertEquals("menu", nav.calls.last())
                    feed!!.close(); feed = null
                }
            }
            private fun historySteps() {
                step {
                    open(AccountHistoryScreen(assets, nav, account, fromProfile = true))
                    capture("history-loading")
                    assertTrue(actor<TextButton>("history-next").isDisabled)
                    wire.reply("/v1/me/stats", stats())
                    wire.reply("/v1/me/matches", history(20))
                }
                step {
                    assertEquals("20", actor<Label>("history-stat-0").text.toString())
                    assertFalse(actor<TextButton>("history-next").isDisabled)
                    assertTrue(actor<TextButton>("history-previous").isDisabled)
                    capture("history")
                    val columnX = actor<Label>("history-match-${id(200)}-1").localToStageCoordinates(Vector2()).x
                    (0 until 20).forEach { index ->
                        assertEquals("History column shifted at row $index", columnX,
                            actor<Label>("history-match-${id(200 + index)}-1").localToStageCoordinates(Vector2()).x, .1f)
                    }
                    capture("history-compact", 1280, 720)
                    capture("history-tall", 1200, 900)
                    capture("history-wide", 1920, 900)
                    val scroll = actor<ScrollPane>("history-scroll")
                    current!!.stage.scrollFocus = scroll
                    Gdx.input.inputProcessor.scrolled(0f, 5f)
                    current!!.render(.1f)
                    assertTrue(scroll.scrollY > 0f)
                    scroll.scrollPercentY = 1f; scroll.updateVisualScroll()
                    capture("history-scrolled")
                    click("history-next")
                    assertTrue(wire.pending.single().uri.query.contains("offset=20"))
                    assertTrue(actor<TextButton>("history-previous").isDisabled)
                    wire.reply("/v1/me/matches", history(3))
                }
                step {
                    assertTrue(actor<Label>("history-page").text.contains("2"))
                    assertTrue(actor<TextButton>("history-next").isDisabled)
                    assertFalse(actor<TextButton>("history-previous").isDisabled)
                    capture("history-page-2")
                    click("history-previous")
                    wire.reply("/v1/me/matches", history(3))
                }
                step {
                    assertTrue(actor<Label>("history-page").text.contains("1"))
                    capture("history-short")
                    click("history-retry")
                    wire.reply("/v1/me/stats", "{}", 503)
                    wire.reply("/v1/me/matches", "[]")
                }
                step {
                    assertTrue(actor<Label>("history-stats-status").text.isNotBlank())
                    capture("history-empty-stats-error")
                    click("history-retry")
                    wire.reply("/v1/me/stats", stats())
                    wire.reply("/v1/me/matches", "{}", 503)
                }
                step {
                    assertTrue(actor<Label>("history-status").text.isNotBlank())
                    capture("history-error")
                    click("history-profile"); assertEquals("account", nav.calls.last())
                    click("back"); assertEquals("menu", nav.calls.last())
                    Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE)
                    assertEquals("account", nav.calls.last())
                    open(AccountScreen(assets, nav, account))
                    assertNotNull(actor<Actor>("account-play"))
                    click("account-history"); assertEquals("history-profile", nav.calls.last())
                    open(AccountHistoryScreen(assets, nav, account))
                    wire.reply("/v1/me/stats", stats())
                    wire.reply("/v1/me/matches", history(3))
                }
                step {
                    Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE)
                    assertEquals("menu", nav.calls.last())
                    click("history-profile"); assertEquals("account", nav.calls.last())
                }
            }
            private inline fun <reified T : Actor> actor(id: String): T =
                current!!.stage.root.findActor<T>(id) ?: error("Missing $id")
            private fun click(id: String) {
                val actor = actor<Actor>(id)
                val point = current!!.viewport.project(actor.localToStageCoordinates(Vector2(actor.width / 2, actor.height / 2)))
                Gdx.input.inputProcessor.touchDown(point.x.toInt(), 899 - point.y.toInt(), 0, Input.Buttons.LEFT)
                Gdx.input.inputProcessor.touchUp(point.x.toInt(), 899 - point.y.toInt(), 0, Input.Buttons.LEFT)
                current!!.render(.05f)
            }
            private fun capture(name: String, width: Int = 1600, height: Int = 900) {
                val screen = current!!
                val buffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
                try {
                    HdpiUtils.setMode(HdpiMode.Pixels)
                    buffer.begin(); screen.resize(width, height); screen.render(.05f)
                    for (id in listOf("back", "history-profile", "friend-add", "friends-invites", "history-retry", "history-stat-0")) {
                        val actor = screen.stage.root.findActor<Actor>(id) ?: continue
                        val origin = actor.localToStageCoordinates(Vector2())
                        assertTrue("$name $id outside viewport horizontally", origin.x >= 20f && origin.x + actor.width <= 1580f)
                        assertTrue("$name $id outside viewport vertically", origin.y >= 20f && origin.y + actor.height <= 880f)
                    }
                    val image = Pixmap.createFromFrameBuffer(0, 0, width, height)
                    try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/account-social-menu/$name.png"), image, 6, true) }
                    finally { image.dispose(); buffer.end() }
                } finally { buffer.dispose(); HdpiUtils.setMode(HdpiMode.Logical) }
                screen.resize(1600, 900)
            }
            override fun dispose() { current?.dispose(); feed?.close(); account.close(); assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Cursed Grid account/social smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("ACCOUNT_SOCIAL_MENU_UI_OK: profile, friends, requests, invites, history, pagination, scrolling, busy/error/empty states and four aspect ratios")
    }

    private fun social() = """{
        "friends":[${(1..6).joinToString(",") { n -> """{"player_id":"${id(n)}","username":"${if (n == 1) longName else "Player_$n"}","status":"${if (n == 2) "online" else if (n == 3) "away" else "offline"}"}""" }}],
        "friend_requests":[{"id":"${id(20)}","player_id":"${id(22)}","username":"$longName","direction":"incoming"},
                           {"id":"${id(21)}","player_id":"${id(23)}","username":"Outgoing_player","direction":"outgoing"}],
        "match_invites":[{"id":"${id(30)}","player_id":"${id(40)}","username":"$longName","direction":"incoming","status":"pending","expires_at":"2026-12-10T12:15:00Z"},
                         {"id":"${id(31)}","player_id":"${id(41)}","username":"Accepted_player","direction":"outgoing","status":"accepted","expires_at":"2026-12-10T12:15:00Z"},
                         {"id":"${id(32)}","player_id":"${id(42)}","username":"Outgoing_player","direction":"outgoing","status":"pending","expires_at":"2026-12-10T12:15:00Z"}]
    }"""
    private fun stats() = """{"player_id":"${id(101)}","matches":20,"wins":10,"losses":8,"draws":2,"win_rate":0.5}"""
    private fun history(count: Int) = (0 until count).joinToString(",", "[", "]") { n -> """
        {"match_id":"${id(200 + n)}","mode":"${if (n % 2 == 0) "MOBA" else "CLASSIC"}","winner":"WHITE",
         "reason":"${if (n % 3 == 0) "INSUFFICIENT_MATERIAL" else if (n % 3 == 1) "TIMEOUT" else "CHECKMATE"}",
         "started_at":"2026-12-10T10:00:00Z","finished_at":"2026-12-10T11:00:00Z",
         "players":[{"player_id":"${id(101)}","side":"${if (n % 2 == 0) "WHITE" else "BLACK"}","outcome":"${if (n % 3 == 0) "LOSS" else if (n % 3 == 1) "WIN" else "DRAW"}"}]}
    """ }
}
