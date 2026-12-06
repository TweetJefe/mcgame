package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonWriter
import game.heroes.AbilityRequest
import game.heroes.HeroType
import game.heroes.bolotnik.BolotnikAbility
import model.FigureColor
import model.Position
import model.figures.Knight
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.mobachess.assets.GameAssets
import org.mobachess.screen.MatchScreen
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.LocalSandboxSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.OnlineGameTransport

/** Снимки получены реальными действиями Python Game/Sandbox через PlayerViewBuilder. */
class MudAndCheckUiSmoke {
    @Test fun sandboxMudAndCheckMateRenderForBothViewersAndClearOnNewState() {
        assumeTrue(System.getProperty("mobachess.mudCheckUiSmoke") == "true")
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            override fun create() { assets = GameAssets() }
            override fun render() {
                try { runFlow() } catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            private val navigation = object : ScreenNavigation {
                override fun menu() {}
                override fun heroes() {}
                override fun localMatch() {}
                override fun sandbox() {}
                override fun match(session: GameSession) {}
            }
            private fun runFlow() {
                for ((side, sandbox) in listOf("WHITE" to true, "WHITE" to false, "BLACK" to false)) {
                    var incoming: ((GameServerMessage) -> Unit)? = null
                    val transport = object : OnlineGameTransport {
                        override fun connect(url: String, onOpen: () -> Unit) = onOpen()
                        override fun send(message: String) {}
                        override fun close() {}
                        override fun close(finalMessage: String?) {}
                    }
                    val session = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, _ ->
                        incoming = message; transport
                    }, sandbox = sandbox)
                    session.connect()
                    fun emit(type: String, payload: String, version: Long? = 1) {
                        incoming!!(GameProtocol.decode("""{"protocol_version":1,"type":"$type","request_id":null,"match_id":"mud-check","state_version":$version,"payload":$payload}"""))
                    }
                    fun fixture(name: String): String {
                        val text = javaClass.classLoader.getResourceAsStream("fixtures/board-status/$name.json")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        return JsonReader().parse(text).apply { get("viewer_side").set(side) }.toJson(JsonWriter.OutputType.json)
                    }
                    emit("Authenticated", "{}", null)
                    emit("Snapshot", fixture("sandbox-mud"))
                    val ui = OnlineMatchScreen(assets, navigation, session)
                    try {
                        ui.resize(1600, 900); ui.show(); ui.render(0f)
                        assertEquals(2, session.state!!.terrain.mud.size)
                        capture("mud-${if (sandbox) "sandbox" else side}")
                        emit("Snapshot", fixture("sandbox-cleared"), 2)
                        ui.render(0f)
                        assertTrue(session.state!!.terrain.mud.isEmpty())
                        if (sandbox) continue
                        emit("Snapshot", fixture("check"), 3)
                        ui.render(0f)
                        val notice = ui.stage.root.findActor<Actor>("king-threat-notice")!!
                        assertTrue(notice.isVisible)
                        assertEquals("Шах белому королю", ui.stage.root.findActor<Label>("king-threat-text").text.toString())
                        capture("check-$side")
                        emit("Snapshot", fixture("check-resolved"), 4)
                        ui.render(0f)
                        assertFalse(notice.isVisible)
                        capture("check-resolved-$side")
                        emit("Snapshot", fixture("mate"), 5)
                        ui.render(0f)
                        assertTrue(notice.isVisible)
                        assertEquals("Мат • " + if (side == "WHITE") "Вы проиграли" else "Вы победили",
                            ui.stage.root.findActor<Label>("king-threat-text").text.toString())
                        capture("mate-$side")
                        emit("Snapshot", fixture("stalemate"), 6)
                        ui.render(0f)
                        assertFalse(notice.isVisible)
                    } finally { ui.hide(); ui.dispose() }
                }
                val local = LocalSandboxSession()
                assertTrue(local.place(Knight::class.java, HeroType.BOLOTNIK, FigureColor.WHITE, Position(1,1)).isSuccess)
                for (square in listOf(Position(2,2), Position(2,3)))
                    assertTrue(local.cast(AbilityRequest(Position(1,1), BolotnikAbility.MUD, square, null, false)).isSuccess)
                val ui = MatchScreen(local, assets, false, navigation)
                try {
                    ui.resize(1600,900); ui.show(); ui.render(0f)
                    assertEquals(2, local.snapshot().terrain().cells().size)
                    capture("mud-local-sandbox")
                    local.clearBoard(); ui.render(0f)
                    assertTrue(local.snapshot().terrain().cells().isEmpty())
                } finally { ui.hide(); ui.dispose() }
            }
            private fun capture(name: String) {
                val image = Pixmap.createFromFrameBuffer(0,0,1600,900)
                try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/mud-check/$name.png"), image, 6, true) }
                finally { image.dispose() }
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Mud and check rendering smoke"); setWindowedMode(1600,900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
    }
}
