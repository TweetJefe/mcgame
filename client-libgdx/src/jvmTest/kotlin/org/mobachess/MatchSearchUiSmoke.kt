package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.Preferences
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
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.mobachess.assets.GameAssets
import org.mobachess.desktop.MobaChessApp
import org.mobachess.presentation.HeroCatalog
import org.mobachess.screen.DraftScreen
import org.mobachess.screen.HeroesScreen
import org.mobachess.screen.MainMenuScreen
import org.mobachess.screen.OnlineDraftScreen
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.screen.SettingsScreen
import org.mobachess.session.GameSession
import org.mobachess.session.online.MatchSearchController
import org.mobachess.session.online.MatchSearchPhase
import org.mobachess.session.online.OnlineGameSession
import java.lang.reflect.Proxy

/** Настоящие GL/Scene2D и маршруты приложения; серверные события доставляет fake transport. */
object MatchSearchUiSmoke {
    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            lateinit var assets: GameAssets
            lateinit var app: MobaChessApp
            val wires = mutableListOf<MatchSearchControllerTest.Wire>()
            val sessions = mutableListOf<OnlineGameSession>()
            var now = 0L
            val search = MatchSearchController(createSession = {
                OnlineGameSession("wss://fake", "ticket", { it() }, MatchSearchControllerTest.Retry(),
                    createTransport = { incoming, error -> MatchSearchControllerTest.Wire(incoming, error).also(wires::add) }).also(sessions::add)
            }, nanoTime = { now })
            var step = 0
            override fun create() {
                try {
                    assets = GameAssets()
                    verifyMenu()
                    val preferences = Proxy.newProxyInstance(Preferences::class.java.classLoader, arrayOf(Preferences::class.java)) { _, method, values ->
                        when (method.name) {
                            "getFloat", "getBoolean", "getString" -> values[1]
                            "flush" -> null
                            else -> error("Unexpected preference call: ${method.name}")
                        }
                    } as Preferences
                    app = MobaChessApp(preferences, search)
                    // Используем готовую загрузку ресурсов существующего smoke-входа, без реального backend.
                    System.setProperty("mobachess.accountUiSmoke", "true")
                    try { app.create() } finally { System.clearProperty("mobachess.accountUiSmoke") }
                    app.menu()
                } catch (error: Throwable) { failure = error; Gdx.app.exit() }
            }
            override fun render() {
                if (failure != null) return
                try {
                    app.render()
                    if (app.screen == null) return
                    when (step++) {
                        0 -> { assertTrue(app.screen is MainMenuScreen); app.play() }
                        1 -> { assertTrue("Offline Play must keep local draft", app.screen is DraftScreen); app.menu() }
                        2 -> { search.start(); wires.last().emit("Authenticated"); app.heroes() }
                        3 -> { assertTrue(app.screen is HeroesScreen); assertEquals(MatchSearchPhase.SEARCHING, search.state.phase); app.menu() }
                        4 -> {
                            assertTrue(app.screen is MainMenuScreen)
                            assertEquals("Ищем…", (app.screen as MainMenuScreen).stage.root.findActor<TextButton>("play").text.toString())
                            assertEquals(1, wires.last().commands.count { it == "QueueJoin" })
                            app.settings()
                        }
                        5 -> {
                            assertTrue(app.screen is SettingsScreen)
                            wires.last().emit("MatchFound", """{"phase":"DRAFT"}""", "draft")
                            wires.last().emit("DraftSnapshot", draftPayload(), "draft", 7)
                            // Переход, уже поставленный в очередь, не должен перезаписать найденный матч.
                            app.menu(); app.render()
                            assertTrue(app.screen is OnlineDraftScreen)
                            assertSame(sessions.last(), (app.screen as OnlineDraftScreen).session)
                            assertEquals(13_337L, sessions.last().draftState!!.clocks.actionMs)
                            assertFalse(wires.last().closed)
                            assertEquals(listOf("Authenticate", "QueueJoin"), wires.last().commands)
                            captureApp("draft-from-settings")
                        }
                        6 -> { assertTrue(app.screen is OnlineDraftScreen); app.menu() }
                        7 -> { assertTrue(wires.last().closed); search.start(); wires.last().emit("Authenticated"); app.heroes() }
                        8 -> {
                            assertTrue(app.screen is HeroesScreen)
                            wires.last().emit("MatchFound", """{"phase":"MATCH"}""", "recovered-match")
                            app.render()
                            assertTrue(app.screen is OnlineMatchScreen)
                            assertSame(sessions.last(), (app.screen as OnlineMatchScreen).session)
                            assertFalse(wires.last().closed)
                            assertEquals(listOf("Authenticate", "QueueJoin"), wires.last().commands)
                            Gdx.app.exit()
                        }
                    }
                } catch (error: Throwable) { failure = error; Gdx.app.exit() }
            }
            private fun verifyMenu() {
                var localCalls = 0
                val navigation = object : ScreenNavigation {
                    override val onlineConfigured = true
                    override val accountName = "Player"
                    override fun menu() {}
                    override fun heroes() {}
                    override fun settings() {}
                    override fun sandbox() {}
                    override fun match(session: GameSession) {}
                    override fun localMatch() { localCalls++ }
                    override fun play() { search.start() }
                }
                val menu = MainMenuScreen(assets, navigation, HeroCatalog(), matchSearch = search)
                try {
                    menu.resize(1600, 900); menu.show(); capture(menu, "idle")
                    click(menu, "play"); now = 3_000_000_000L; capture(menu, "connecting")
                    assertEquals("Поиск…", menu.stage.root.findActor<TextButton>("play").text.toString())
                    wires.last().emit("Authenticated"); now = 12_000_000_000L
                    capture(menu, "searching"); capture(menu, "searching-compact", 1280, 720)
                    val detail = menu.stage.root.findActor<Label>("play-search-detail")
                    assertEquals("0:12 · Отмена", detail.text.toString())
                    menu.stage.keyboardFocus = menu.stage.root.findActor("play")
                    Gdx.input.inputProcessor.keyDown(Input.Keys.ENTER)
                    assertTrue(wires.last().closed); capture(menu, "cancelled")
                    click(menu, "play"); wires.last().emit("Authenticated")
                    wires.last().failure("Connection closed (1006)"); now += 5_000_000_000L
                    capture(menu, "reconnecting")
                    search.cancel(); click(menu, "play")
                    wires.last().emit("ProtocolError", """{"code":"AUTH_EXPIRED"}""")
                    search.takeFoundSession(); capture(menu, "error")
                    assertEquals("Повторить", menu.stage.root.findActor<TextButton>("play").text.toString())
                    click(menu, "play"); wires.last().emit("Authenticated")
                    wires.last().emit("MatchFound", """{"phase":"DRAFT"}""", "preview")
                    capture(menu, "found")
                    val transferred = search.takeFoundSession()!!
                    menu.dispose()
                    assertFalse("Menu disposal must not close transferred session", wires.last().closed)
                    transferred.close()
                    val returned = MainMenuScreen(assets, navigation, HeroCatalog(), matchSearch = search)
                    returned.resize(1600, 900); returned.show()
                    click(returned, "local-play"); assertEquals(1, localCalls)
                    returned.dispose()
                } finally { search.close() }
            }
            private fun click(menu: MainMenuScreen, id: String) {
                menu.render(.05f)
                val actor = menu.stage.root.findActor<Actor>(id) ?: error("Missing $id")
                val point = menu.viewport.project(actor.localToStageCoordinates(Vector2(actor.width / 2, actor.height / 2)))
                Gdx.input.inputProcessor.touchDown(point.x.toInt(), 899 - point.y.toInt(), 0, Input.Buttons.LEFT)
                Gdx.input.inputProcessor.touchUp(point.x.toInt(), 899 - point.y.toInt(), 0, Input.Buttons.LEFT)
            }
            private fun capture(menu: MainMenuScreen, name: String, width: Int = 1600, height: Int = 900) {
                val buffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
                try {
                    HdpiUtils.setMode(HdpiMode.Pixels)
                    buffer.begin(); menu.resize(width, height); menu.render(.05f)
                    writeImage(name, width, height)
                } finally { buffer.end(); buffer.dispose(); HdpiUtils.setMode(HdpiMode.Logical); menu.resize(1600, 900) }
            }
            private fun captureApp(name: String) = writeImage(name, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
            private fun writeImage(name: String, width: Int, height: Int) {
                val image = Pixmap.createFromFrameBuffer(0, 0, width, height)
                try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/match-search/$name.png"), image, 6, true) }
                finally { image.dispose() }
            }
            override fun dispose() { if (::app.isInitialized) app.dispose(); if (::assets.isInitialized) assets.dispose(); search.close() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Cursed Grid search smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("MATCH_SEARCH_UI_OK: real menu states/input, offline Play, one queue across heroes/settings, same live session and clocks in draft, stale navigation rejected, match resume")
    }

    private fun draftPayload() = """
        {"phase":"SELECTION","step":0,"viewer_side":"WHITE","expected":{"side":"WHITE","kind":"BAN"},
        "catalog":[{"id":"ZEUS","display_name":"Зевс","role":"ROOK"}],"quotas":{"ROOK":1},"order":[{"side":"WHITE","kind":"BAN"}],
        "bans":[],"rosters":{"WHITE":[],"BLACK":[]},"available_heroes":["ZEUS"],"assignments":[],"placement_targets":{},
        "clocks":{"action_ms":13337,"reserve_ms":{"WHITE":15000,"BLACK":14000},"preparation_ms":15000},"actions":[]}
    """
}
