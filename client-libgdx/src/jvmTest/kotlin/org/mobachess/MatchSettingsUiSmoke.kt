package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.Preferences
import com.badlogic.gdx.Screen
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.graphics.glutils.HdpiMode
import com.badlogic.gdx.graphics.glutils.HdpiUtils
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Slider
import com.badlogic.gdx.scenes.scene2d.ui.Window
import com.badlogic.gdx.utils.JsonReader
import model.Position
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.MatchController
import org.mobachess.render.BoardGeometry
import org.mobachess.screen.MatchScreen
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.LocalGameSession
import org.mobachess.session.LocalSandboxSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.settings.ClientSetting
import org.mobachess.settings.ClientSettings
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.OnlineGameTransport
import java.lang.reflect.Proxy
import kotlin.math.roundToInt

/** Настоящий GL и ввод; сетевые снимки приходят через подменный транспорт, без сервера. */
object MatchSettingsUiSmoke {
    private class StoredSettings {
        val data = mutableMapOf<String, Any>()
        var flushes = 0
        val preferences = Proxy.newProxyInstance(Preferences::class.java.classLoader,
            arrayOf(Preferences::class.java)) { proxy, method, args ->
            when (method.name) {
                "getFloat", "getBoolean" -> data[args[0] as String] ?: args[1]
                "putFloat", "putBoolean" -> { data[args[0] as String] = args[1]; proxy }
                "flush" -> { flushes++; null }
                else -> error(method.name)
            }
        } as Preferences
        val settings = ClientSettings(preferences)
        fun checkSaved() {
            val restored = ClientSettings(preferences)
            ClientSetting.entries.forEach { assertEquals(settings[it], restored[it], 0f) }
            assertEquals(settings.showPieceType, restored.showPieceType)
            assertTrue(flushes > 0)
        }
    }

    private val navigation = object : ScreenNavigation {
        override fun menu() { error("Settings must preserve the match screen") }
        override fun settings() { error("Settings must stay in the match Stage") }
        override fun heroes() { error("Unexpected navigation") }
        override fun localMatch() { error("Match must not restart") }
        override fun sandbox() { error("Unexpected navigation") }
        override fun match(session: GameSession) { error("Match must not restart") }
    }

    private class Ui(val screen: Screen, val stage: Stage) {
        val input get() = Gdx.input.inputProcessor
        init { screen.resize(1600, 900); screen.show(); render() }
        fun render() = screen.render(.05f)
        inline fun <reified T : Actor> actor(name: String): T =
            stage.root.findActor(name) ?: error("Missing $name")
        fun key(code: Int) { input.keyDown(code); input.keyUp(code); render() }
        fun click(name: String) {
            val a = actor<Actor>(name)
            val p = a.localToStageCoordinates(Vector2(a.width / 2f, a.height / 2f))
            stage.stageToScreenCoordinates(p)
            pointer(p)
        }
        fun pointer(p: Vector2, button: Int = Input.Buttons.LEFT) {
            input.touchDown(p.x.roundToInt(), p.y.roundToInt(), 0, button)
            input.touchUp(p.x.roundToInt(), p.y.roundToInt(), 0, button)
            render()
        }
        fun cell(row: Int, column: Int, button: Int = Input.Buttons.LEFT) {
            val at = BoardGeometry().anchor(Position(row, column))
            val point = stage.stageToScreenCoordinates(Vector2(at.x, at.y))
            pointer(point, button)
        }
        fun open(prefix: String, menuName: String = "$prefix-menu", captureMenu: Boolean = false) {
            click(menuName)
            if (captureMenu) capture("$prefix-menu-with-settings")
            click("$prefix-settings")
            assertTrue(actor<Window>("match-settings-overlay").isVisible)
            assertFalse(actor<Window>("$prefix-pause-menu").isVisible)
            assertEquals("setting-master", stage.keyboardFocus.name)
        }
        fun adjust(store: StoredSettings) {
            key(Input.Keys.HOME)
            assertEquals(0f, store.settings[ClientSetting.MASTER], 0f)
            key(Input.Keys.END)
            key(Input.Keys.LEFT)
            assertEquals(.99f, store.settings[ClientSetting.MASTER], .0001f)
            key(Input.Keys.TAB)
            assertEquals("setting-effects", stage.keyboardFocus.name)
            key(Input.Keys.TAB)
            assertEquals("setting-music", stage.keyboardFocus.name)
            key(Input.Keys.HOME); key(Input.Keys.RIGHT)
            assertEquals(.01f, store.settings[ClientSetting.MUSIC], .0001f)
            key(Input.Keys.TAB)
            assertEquals("setting-brightness", stage.keyboardFocus.name)
            key(Input.Keys.HOME); key(Input.Keys.RIGHT)
            assertEquals(.51f, store.settings[ClientSetting.BRIGHTNESS], .0001f)
            key(Input.Keys.TAB)
            assertEquals("setting-show-piece-type", stage.keyboardFocus.name)
            key(Input.Keys.SPACE)
            assertFalse(store.settings.showPieceType)
            key(Input.Keys.ENTER)
            assertTrue(store.settings.showPieceType)
            key(Input.Keys.ENTER)
            assertFalse(store.settings.showPieceType)
            store.checkSaved()
            assertEquals(.0099f, store.settings.musicGain, .0001f)
            stage.keyboardFocus = actor<Slider>("setting-master")
        }
        fun blockGameKeys() {
            listOf(Input.Keys.Q, Input.Keys.W, Input.Keys.F, Input.Keys.ENTER).forEach(::key)
            cell(1, 0); cell(2, 0); cell(1, 0, Input.Buttons.RIGHT)
            assertTrue(actor<Window>("match-settings-overlay").isVisible)
        }
        fun backAndResume(prefix: String, keyboard: Boolean = true) {
            if (keyboard) key(Input.Keys.ESCAPE) else click("match-settings-back")
            assertFalse(actor<Window>("match-settings-overlay").isVisible)
            assertTrue(actor<Window>("$prefix-pause-menu").isVisible)
            assertEquals("$prefix-pause-close", stage.keyboardFocus.name)
            key(Input.Keys.ENTER)
            assertFalse(actor<Window>("$prefix-pause-menu").isVisible)
        }
        fun capture(name: String, width: Int = 1600, height: Int = 900) {
            val buffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
            try {
                HdpiUtils.setMode(HdpiMode.Pixels)
                buffer.begin(); screen.resize(width, height); render()
                val image = Pixmap.createFromFrameBuffer(0, 0, width, height)
                try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/match-settings-ui/$name.png"), image, 6, true) }
                finally { image.dispose(); buffer.end() }
            } finally { buffer.dispose(); HdpiUtils.setMode(HdpiMode.Logical) }
            screen.resize(1600, 900)
        }
    }

    private inline fun <reified T> field(owner: Any, name: String): T =
        owner.javaClass.getDeclaredField(name).let { it.isAccessible = true; it.get(owner) as T }

    private fun local(assets: GameAssets, sandbox: Boolean = false) {
        val store = StoredSettings()
        val session = if (sandbox) LocalSandboxSession() else LocalGameSession.preview()
        if (!sandbox) assertTrue(session.move(Position(1, 0), Position(2, 0)).isSuccess)
        val screen = MatchScreen(session, assets, ownsAssets = false, navigation = navigation, settings = store.settings)
        val ui = Ui(screen, screen.stage)
        try {
            val controller = field<MatchController>(screen, "controller")
            val geometry = field<BoardGeometry>(screen, "geometry")
            val processor = ui.input
            val original = session.snapshot()
            ui.open("local", if (sandbox) "sandbox-menu" else "local-menu", captureMenu = !sandbox)
            val selected = controller.selected
            ui.adjust(store)
            ui.blockGameKeys()
            assertSame(session, controller.session)
            assertSame(processor, ui.input)
            assertEquals(original.version(), session.snapshot().version())
            assertEquals(original.turn().number(), session.snapshot().turn().number())
            assertEquals(selected, controller.selected)
            assertNull(controller.spell)
            assertFalse(geometry.flipped)
            if (!sandbox) {
                ui.capture("local-settings")
                ui.capture("local-settings-narrow", 1280, 1024)
                ui.capture("local-settings-wide", 1920, 900)
            }
            ui.backAndResume("local")
            assertSame(controller, field<MatchController>(screen, "controller"))
            assertSame(session, controller.session)
            if (!sandbox) {
                ui.key(Input.Keys.ENTER)
                assertEquals(original.turn().number() + 1, session.snapshot().turn().number())
            }
            ui.open("local", if (sandbox) "sandbox-menu" else "local-menu")
            assertEquals(store.settings[ClientSetting.MUSIC], ui.actor<Slider>("setting-music").value, 0f)
            assertFalse(store.settings.showPieceType)
            ui.backAndResume("local", keyboard = false)
            ui.capture(if (sandbox) "local-sandbox-resumed" else "local-resumed")
        } finally { screen.hide(); screen.dispose() }
    }

    private fun online(assets: GameAssets, sandbox: Boolean = false) {
        val store = StoredSettings()
        lateinit var incoming: (GameServerMessage) -> Unit
        var connections = 0
        var closes = 0
        val sent = mutableListOf<String>()
        val session = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, _ ->
            incoming = message
            object : OnlineGameTransport {
                override fun connect(url: String, onOpen: () -> Unit) { connections++; onOpen() }
                override fun send(message: String) { sent += message }
                override fun close() { closes++ }
                override fun close(finalMessage: String?) { closes++ }
            }
        }, sandbox = sandbox)
        fun receive(json: String) = incoming(GameProtocol.decode(json))
        fun snapshot(version: Int, seconds: Int, moved: Boolean = true) {
            val row = if (version == 1) 1 else 2
            val events = if (version == 1) "[]" else """[{"id":1,"kind":"MOVE","turn_number":1,"actor_id":1,
                "from_position":{"row":1,"column":0},"to_position":{"row":2,"column":0}}]"""
            receive("""{"protocol_version":1,"type":"Snapshot","match_id":"settings-live",
                "state_version":$version,"payload":{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE",
                "turn_number":1,"move_used":$moved,"pieces":[{"id":1,"side":"WHITE","body":"PAWN",
                "hero_id":"LESHY","position":{"row":$row,"column":0}}],"events":$events,
                "sandbox":{"enabled":true,"unlimited":true,"catalog":[{"body":"PAWN","title":"Пешка"}]},
                "clock":{"white_ns":${seconds * 1_000_000_000L},"black_ns":99000000000,"running_side":"WHITE"},
                "outcome":{"finished":false}}}""")
        }
        session.connect()
        receive("""{"protocol_version":1,"type":"Authenticated","payload":{}}""")
        snapshot(1, 99)
        val screen = OnlineMatchScreen(assets, navigation, session, store.settings)
        val ui = Ui(screen, screen.stage)
        try {
            val processor = ui.input
            ui.open("online", captureMenu = !sandbox)
            val sentBefore = sent.size
            ui.adjust(store)
            ui.blockGameKeys()
            assertEquals(sentBefore, sent.size)
            snapshot(1, 95)
            ui.render()
            assertEquals(1L, session.state!!.version)
            assertEquals(95_000_000_000L, session.state!!.clock.whiteNs)
            snapshot(2, 90)
            ui.render()
            assertEquals(2L, session.state!!.version)
            assertEquals(1L, session.state!!.events.single().id)
            assertEquals(2, session.state!!.pieces.single().position.row)
            assertEquals(90_000_000_000L, session.state!!.clock.whiteNs)
            if (!sandbox) assertTrue(field<Label>(screen, "clocksLabel").text.contains("1:30"))
            assertEquals("settings-live", session.currentMatchId)
            assertSame(session, screen.session)
            assertSame(processor, ui.input)
            assertEquals(1, connections)
            assertEquals(0, closes)
            if (!sandbox) {
                ui.capture("online-settings")
                ui.capture("online-settings-narrow", 1280, 1024)
                ui.capture("online-settings-wide", 1920, 900)
            }
            ui.backAndResume("online", keyboard = false)
            assertSame(session, screen.session)
            assertEquals(2L, session.state!!.version)
            assertEquals("settings-live", session.currentMatchId)
            ui.key(Input.Keys.ENTER)
            assertEquals(1, sent.count { JsonReader().parse(it).getString("type") == "EndTurn" })
            assertEquals(1, connections)
            assertEquals(0, closes)
            ui.open("online")
            ui.key(Input.Keys.ESCAPE)
            ui.key(Input.Keys.ESCAPE)
            assertFalse(ui.actor<Window>("online-pause-menu").isVisible)
            enterAcrossModals(ui) { sent.count { JsonReader().parse(it).getString("type") == "EndTurn" } }
            ui.capture(if (sandbox) "online-sandbox-resumed" else "online-resumed")
        } finally { screen.hide(); screen.dispose() }
        assertEquals(1, closes)
    }

    private fun enterAcrossModals(ui: Ui, ends: () -> Int) {
        listOf(false, true).forEach { settings ->
            val modal = if (settings) "settings" else "menu"
            fun open() {
                ui.click("online-menu")
                if (settings) ui.click("online-settings")
            }
            fun closeWithMouse() {
                if (settings) ui.click("match-settings-back")
                ui.click("online-pause-close")
                assertFalse(ui.actor<Window>("online-pause-menu").isVisible)
                assertFalse(ui.actor<Window>("match-settings-overlay").isVisible)
            }
            fun freshPress() {
                val before = ends()
                ui.input.keyDown(Input.Keys.ENTER)
                repeat(3) { ui.input.keyDown(Input.Keys.ENTER) }
                ui.input.keyUp(Input.Keys.ENTER)
                ui.render()
                assertEquals("Fresh Enter after $modal must submit exactly once", before + 1, ends())
            }

            val beforeBoardPress = ends()
            ui.input.keyDown(Input.Keys.ENTER)
            assertEquals(beforeBoardPress + 1, ends())
            open()
            ui.input.keyUp(Input.Keys.ENTER)
            ui.render()
            closeWithMouse()
            freshPress()

            open()
            val beforeModalPress = ends()
            ui.input.keyDown(Input.Keys.ENTER)
            ui.render()
            assertEquals(beforeModalPress, ends())
            closeWithMouse()
            repeat(3) { ui.input.keyDown(Input.Keys.ENTER) }
            ui.render()
            assertEquals("Held Enter from $modal must not submit after mouse close", beforeModalPress, ends())
            ui.input.keyUp(Input.Keys.ENTER)
            ui.render()
            assertEquals(beforeModalPress, ends())
            freshPress()
        }
    }

    private fun withoutSettings(assets: GameAssets) {
        val screen = MatchScreen(LocalGameSession.preview(), assets, ownsAssets = false, navigation = navigation)
        val ui = Ui(screen, screen.stage)
        try {
            ui.click("local-menu")
            assertNull(screen.stage.root.findActor<Actor>("local-settings"))
            assertNull(screen.stage.root.findActor<Actor>("match-settings-overlay"))
        } finally { screen.hide(); screen.dispose() }
    }

    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            override fun create() { assets = GameAssets() }
            override fun render() {
                try { local(assets); local(assets, true); online(assets); online(assets, true); withoutSettings(assets) }
                catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Cursed Grid match settings smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("MATCH_SETTINGS_UI_OK: local/sandbox and fake-online preserve Stage/session/matchId; " +
            "settings persist; modal input; Enter hold/release across menu/settings; background clocks/events; " +
            "Back/Escape/resume; 3 aspect ratios")
    }
}
