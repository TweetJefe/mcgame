package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.PocketWarriorAnimation
import org.mobachess.render.OnlineAbilityRenderer
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.*

/** Сравнение моделей обычных и призванных пешек в матче и песочнице. */
object PocketWarriorUiSmoke {
    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            override fun create() { assets = GameAssets() }
            override fun render() {
                try {
                    for (sandbox in listOf(false, true)) for (side in listOf("WHITE", "BLACK")) {
                        checkFlow(side, sandbox)
                    }
                } catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            private fun checkFlow(side: String, sandbox: Boolean) {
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
                val navigation = object : ScreenNavigation {
                    override fun menu() {}; override fun heroes() {}; override fun localMatch() {}
                    override fun sandbox() {}; override fun match(session: GameSession) {}
                }
                fun emit(type: String, payload: String, version: Long) {
                    incoming!!(GameProtocol.decode("""{"protocol_version":1,"type":"$type","request_id":null,
                        "match_id":"pocket-warrior-ui","state_version":$version,"payload":$payload}"""))
                }
                val snapshot = """{
                    "phase":"ACTIVE","viewer_side":"$side","active_side":"$side","turn_number":3,"move_used":false,
                    "sandbox":{"enabled":$sandbox,"unlimited":$sandbox,"catalog":[{"body":"PAWN","title":"Пешка"}]},
                    "pieces":[{"id":1,"side":"WHITE","body":"KING","position":{"row":0,"column":0}},
                    {"id":2,"side":"BLACK","body":"KING","position":{"row":7,"column":7}},
                    {"id":3,"side":"WHITE","body":"PAWN","pocket_warrior":true,"position":{"row":2,"column":4}},
                    {"id":4,"side":"BLACK","body":"PAWN","pocket_warrior":true,"position":{"row":5,"column":4}},
                    {"id":5,"side":"WHITE","body":"PAWN","position":{"row":2,"column":3}},
                    {"id":6,"side":"BLACK","body":"PAWN","position":{"row":5,"column":3}}],
                    "clock":{"white_ns":99000000000,"black_ns":99000000000},"outcome":{"finished":false}}
                """
                session.connect()
                emit("Authenticated", "{}", 1)
                emit("Snapshot", snapshot.lineSequence().filterNot { "pocket_warrior" in it }.joinToString("\n"), 1)
                val ui = OnlineMatchScreen(assets, navigation, session)
                val renderer = OnlineAbilityRenderer(assets)
                try {
                    ui.resize(1600, 900)
                    ui.show()
                    ui.render(0f)
                    for (path in PocketWarriorAnimation.paths.values) assertNotNull(assets.textureOrNull(path))
                    val suffix = (if (sandbox) "sandbox" else "match") + "-" + side.lowercase()
                    emit("Snapshot", snapshot, 2)
                    ui.render(0f)
                    capture("bags-$suffix")
                    for (frame in 0 until PocketWarriorAnimation.FRAME_COUNT) {
                        ui.render(if (frame == 0) .03f else .06f)
                        assertEquals(frame, session.warriorSummons.frame(3))
                        assertEquals(frame, session.warriorSummons.frame(4))
                        if (frame == 8 || frame == 13 || frame == 15) capture("summon-$frame-$suffix")
                    }
                    ui.render(.06f)
                    assertNull(session.warriorSummons.frame(3))
                    assertNull(session.warriorSummons.frame(4))
                    val pieces = ClientGameState.decode("pawns", 1, JsonReader().parse(snapshot)).pieces
                    for (piece in pieces.filter { it.body == "PAWN" }) {
                        val color = piece.side.name.lowercase()
                        val folder = if (piece.id in 3..4) "pocket_warrior" else color
                        assertSame(assets.texture("art/defualt-figures/$folder/${color}pawn.png"),
                            renderer.modelRegion(piece)?.texture)
                    }
                    session.select(if (side == "WHITE") 3 else 4)
                    ui.render(0f)
                    capture(suffix)
                } finally {
                    renderer.dispose()
                    ui.dispose()
                }
            }
            private fun capture(name: String) {
                val pixmap = Pixmap.createFromFrameBuffer(0,0,1600,900)
                try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/pocket-warrior-ui/$name.png"), pixmap,6,true) }
                finally { pixmap.dispose() }
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Pocket Warrior smoke"); setWindowedMode(1600,900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("POCKET_WARRIOR_UI_OK: pawns in match and sandbox for both sides")
    }
}
