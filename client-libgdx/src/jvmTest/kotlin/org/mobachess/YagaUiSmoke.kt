package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.*

/** Проверка W на реальном экране с подготовленными сетевыми снимками. */
object YagaUiSmoke {
    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            override fun create() { assets = GameAssets() }
            override fun render() {
                try {
                    for (sandbox in listOf(false, true)) for (side in listOf("WHITE", "BLACK")) {
                        checkFlow(side, sandbox, keyboard = true)
                        checkFlow(side, sandbox, keyboard = false)
                    }
                } catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            private fun checkFlow(side: String, sandbox: Boolean, keyboard: Boolean) {
                var incoming: ((GameServerMessage) -> Unit)? = null
                val sent = mutableListOf<String>()
                val transport = object : OnlineGameTransport {
                    override fun connect(url: String, onOpen: () -> Unit) = onOpen()
                    override fun send(message: String) { sent.add(message) }
                    override fun close() {}
                    override fun close(finalMessage: String?) {}
                }
                val session = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, _ ->
                    incoming = message; transport
                }, sandbox = sandbox)
                val navigation = object : ScreenNavigation {
                    override fun menu() {}; override fun heroes() {}; override fun localMatch() {}
                    override fun sandbox() {}; override fun match(session: GameSession) {}
                }
                fun emit(type: String, payload: String, version: Long) {
                    incoming!!(GameProtocol.decode("""{"protocol_version":1,"type":"$type","request_id":null,
                        "match_id":"yaga-ui","state_version":$version,"payload":$payload}"""))
                }
                fun snapshot(ready: Boolean) = """{
                    "phase":"ACTIVE","viewer_side":"$side","active_side":"$side","turn_number":3,"move_used":false,
                    "sandbox":{"enabled":$sandbox,"unlimited":$sandbox,"catalog":[{"body":"PAWN","title":"Пешка"}]},
                    "pieces":[{"id":1,"side":"WHITE","body":"KING","position":{"row":0,"column":0}},
                    {"id":2,"side":"BLACK","body":"KING","position":{"row":7,"column":7}},
                    {"id":3,"side":"$side","body":"PAWN","hero_id":"BABA_YAGA","position":{"row":3,"column":3},
                    "ultimate_charge":${if(ready) 1 else 0},"ultimate_cost":1,"ultimate_ready":$ready,
                    "abilities":[{"id":"yaga.transform","display_name":"yaga.transform","selection":"NONE","available":$ready}]}],
                    "clock":{"white_ns":99000000000,"black_ns":99000000000},"outcome":{"finished":false}}
                """
                session.connect()
                emit("Authenticated", "{}", 1)
                emit("Snapshot", snapshot(false), 1)
                val ui = OnlineMatchScreen(assets, navigation, session)
                try {
                    ui.resize(1600, 900)
                    ui.show()
                    ui.render(0f)
                    session.select(3)
                    ui.render(0f)
                    fun press(key: Int) {
                        Gdx.input.inputProcessor.keyDown(key)
                        Gdx.input.inputProcessor.keyUp(key)
                    }
                    fun activate() {
                        if (keyboard) return press(Input.Keys.W)
                        val button = ui.stage.root.findActor<Actor>("online-hud-skill-1")
                        val point = button.localToStageCoordinates(Vector2(button.width / 2f, button.height / 2f))
                        ui.stage.stageToScreenCoordinates(point)
                        val x = point.x.toInt()
                        val y = point.y.toInt()
                        Gdx.input.inputProcessor.touchDown(x, y, 0, Input.Buttons.LEFT)
                        Gdx.input.inputProcessor.touchUp(x, y, 0, Input.Buttons.LEFT)
                    }
                    val before = sent.size
                    activate()
                    assertEquals(before, sent.size)
                    emit("Snapshot", snapshot(true), 2)
                    session.select(3)
                    ui.render(0f)
                    assertNull(ui.stage.root.findActor<Actor>("online-hud-key-Q"))
                    assertNotNull(ui.stage.root.findActor<Actor>("online-hud-key-W"))
                    if (keyboard) capture((if (sandbox) "sandbox" else "match") + "-" + side.lowercase())
                    val start = sent.size
                    press(Input.Keys.Q)
                    assertEquals(start, sent.size)
                    activate()
                    val cast = JsonReader().parse(sent.drop(start).single())
                    assertEquals("CastAbility", cast.getString("type"))
                    assertEquals(3, cast.get("payload").getInt("piece_id"))
                    assertEquals("yaga.transform", cast.get("payload").getString("ability_id"))
                    assertNull(cast.get("payload").get("target"))
                } finally { ui.dispose() }
            }
            private fun capture(name: String) {
                val pixmap = Pixmap.createFromFrameBuffer(0,0,1600,900)
                try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/yaga-ui/$name.png"), pixmap,6,true) }
                finally { pixmap.dispose() }
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Yaga smoke"); setWindowedMode(1600,900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("YAGA_UI_OK: W and click in match and sandbox for both sides")
    }
}
