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
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import game.draft.MatchDraft
import model.FigureColor
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.HeroCatalog
import org.mobachess.screen.AccountSessionsScreen
import org.mobachess.screen.DraftScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.screen.ServerAddressScreen
import org.mobachess.screen.SimpleScreen
import org.mobachess.session.GameSession
import org.mobachess.session.LocalDraftSession
import org.mobachess.session.account.AccountSession
import org.mobachess.transport.platform.PlatformAccountApi
import org.mobachess.transport.platform.PlatformHttpTransport
import org.mobachess.transport.platform.PlatformResponse
import java.net.URI
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.function.LongSupplier

/** Настоящие Scene2D-контролы: мышь, клавиатура, блокировка, драфт и подтверждение сессий без сети. */
object CommonControlsUiSmoke {
    private val now = Instant.parse("2026-12-10T12:00:00Z")
    private const val sessionId = "00000000-0000-0000-0000-000000000001"
    private class Wire : PlatformHttpTransport {
        val requests = mutableListOf<String>()
        override fun request(method: String, uri: URI, bearer: String?, body: String?): CompletableFuture<PlatformResponse> {
            requests.add("$method ${uri.path}")
            val response = when (uri.path) {
                "/v1/auth/login" -> """{"access_token":"fake","refresh_token":"fake","expires_in":900,
                    "refresh_expires_at":"2027-01-01T12:00:00Z","session_id":"$sessionId",
                    "player_id":"00000000-0000-0000-0000-000000000002","username":"TestPlayer"}"""
                "/v1/auth/sessions" -> """[{"session_id":"$sessionId","created_at":"2026-12-10T09:00:00Z",
                    "last_used_at":"2026-12-10T12:00:00Z","expires_at":"2027-01-01T12:00:00Z",
                    "current":true,"device_name":"MacBook • Текущее устройство"},
                    {"session_id":"00000000-0000-0000-0000-000000000003","created_at":"2026-12-09T09:00:00Z",
                    "last_used_at":"2026-12-09T12:00:00Z","expires_at":"2027-01-01T12:00:00Z",
                    "current":false,"device_name":"Windows • Игровой компьютер"}]"""
                else -> error("Unexpected request: $method $uri")
            }
            return CompletableFuture.completedFuture(PlatformResponse(200, response))
        }
    }
    private class Navigation : ScreenNavigation {
        var menus = 0
        override fun menu() { menus++ }
        override fun heroes() {}
        override fun localMatch() {}
        override fun sandbox() {}
        override fun match(session: GameSession) {}
    }
    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            lateinit var assets: GameAssets
            var account: AccountSession? = null
            var current: SimpleScreen? = null
            val nav = Navigation()
            val steps = ArrayDeque<() -> Unit>()
            var connected = ""
            var offline = 0
            lateinit var wire: Wire
            override fun create() {
                assets = GameAssets()
                steps.add {
                    open(ServerAddressScreen(assets, nav, "https://example.test/", { connected = it }, { offline++ }))
                    capture("server-field-focus")
                    Gdx.input.inputProcessor.keyDown(Input.Keys.TAB)
                    assertEquals("server-connect", current!!.stage.keyboardFocus.name)
                    capture("server-keyboard-focus")
                    Gdx.input.inputProcessor.keyDown(Input.Keys.ENTER)
                    assertEquals("", connected)
                    capture("server-keyboard-pressed")
                    Gdx.input.inputProcessor.keyUp(Input.Keys.ENTER)
                    assertEquals("https://example.test", connected)
                    val button = actor<TextButton>("server-offline")
                    pointer(button, false)
                    capture("server-hover")
                    pointer(button, true)
                    capture("server-pressed")
                    release(button)
                    assertEquals(1, offline)
                    button.isChecked = false
                    button.isDisabled = true
                    pointer(button, true); release(button)
                    assertEquals(1, offline)
                    capture("server-disabled")
                    Gdx.input.inputProcessor.keyDown(Input.Keys.TAB)
                    assertEquals("server-exit", current!!.stage.keyboardFocus.name)
                    capture("server-compact", 1280, 720)
                    capture("server-wide", 1920, 900)
                }
                steps.add {
                    val draft = LocalDraftSession(LongSupplier { 0L })
                    open(DraftScreen(assets, nav, HeroCatalog(), draft))
                    capture("draft-selection")
                    while (draft.snapshot().phase() == MatchDraft.Phase.SELECTION) {
                        assertEquals(MatchDraft.Result.SUCCESS, draft.choose(draft.available().first()))
                    }
                    current!!.render(.05f)
                    capture("draft-preparation")
                    val hero = draft.snapshot().rosters().getValue(FigureColor.WHITE).first()
                    click("placement-${hero.name}")
                    capture("draft-selected")
                    val target = draft.placementTargets(FigureColor.WHITE, hero).first()
                    click("cell-${target.row}-${target.column}")
                    assertEquals(hero, draft.snapshot().assignments()[target])
                    click("side-BLACK")
                    assertTrue(actor<TextButton>("side-BLACK").isChecked)
                    capture("draft-black")
                }
                steps.add {
                    wire = Wire()
                    account = AccountSession(PlatformAccountApi("https://example.test", wire) { now }, { it() }, { now }, { null })
                    account!!.login("TestPlayer", "password").join()
                    open(AccountSessionsScreen(assets, nav, account!!))
                    capture("sessions-loading")
                }
                steps.add {
                    assertNotNull(actor<Actor>("sessions-current"))
                    capture("sessions-list")
                    click("sessions-revoke-all")
                    capture("sessions-confirmation")
                    assertFalse(wire.requests.any { it.startsWith("DELETE") })
                    click("sessions-cancel")
                    assertNotNull(actor<Actor>("sessions-current"))
                    assertFalse(wire.requests.any { it.startsWith("DELETE") })
                }
            }
            override fun render() {
                try {
                    current?.render(.05f)
                    steps.removeFirstOrNull()?.invoke() ?: Gdx.app.exit()
                } catch (error: Throwable) { failure = error; Gdx.app.exit() }
            }
            private fun open(screen: SimpleScreen) {
                current?.hide(); current?.dispose()
                current = screen
                screen.resize(1600, 900); screen.show(); screen.render(.05f)
            }
            private inline fun <reified T : Actor> actor(name: String): T = current!!.stage.root.findActor(name) ?: error("Missing $name")
            private fun point(actor: Actor): Vector2 = actor.localToStageCoordinates(Vector2(actor.width / 2f, actor.height / 2f))
                .also { current!!.stage.stageToScreenCoordinates(it) }
            private fun pointer(actor: Actor, down: Boolean) {
                val p = point(actor)
                Gdx.input.inputProcessor.mouseMoved(p.x.toInt(), p.y.toInt())
                if (down) Gdx.input.inputProcessor.touchDown(p.x.toInt(), p.y.toInt(), 0, Input.Buttons.LEFT)
                current!!.render(.05f)
            }
            private fun release(actor: Actor) {
                val p = point(actor)
                Gdx.input.inputProcessor.touchUp(p.x.toInt(), p.y.toInt(), 0, Input.Buttons.LEFT)
                current!!.render(.05f)
            }
            private fun click(name: String) { val actor = actor<Actor>(name); pointer(actor, true); release(actor) }
            private fun capture(name: String, width: Int = 1600, height: Int = 900) {
                val screen = current!!
                val buffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
                try {
                    HdpiUtils.setMode(HdpiMode.Pixels)
                    buffer.begin(); screen.resize(width, height); screen.render(.05f)
                    val image = Pixmap.createFromFrameBuffer(0, 0, width, height)
                    try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/common-controls/$name.png"), image, 6, true) }
                    finally { image.dispose(); buffer.end() }
                } finally { buffer.dispose(); HdpiUtils.setMode(HdpiMode.Logical) }
                screen.resize(1600, 900)
            }
            override fun dispose() { current?.dispose(); account?.close(); assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Cursed Grid common controls smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("COMMON_CONTROLS_UI_OK: pointer/keyboard activation, disabled actions, draft selection/placement, session confirmation/cancel and window sizes")
    }
}
