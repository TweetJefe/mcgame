package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.utils.JsonReader
import game.heroes.AbilityRequest
import game.heroes.leshy.LeshyAbility
import model.Position
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.screen.MatchScreen
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.LocalGameSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.OnlineGameTransport

/** Настоящие кнопки и Enter на локальном и серверном экранах, без сетевого сервера. */
object EndTurnUiSmoke {
    private fun pos(cell: String) = Position(cell[1] - '1', cell[0] - 'a')
    private fun enter() {
        Gdx.input.inputProcessor.keyDown(Input.Keys.ENTER)
        Gdx.input.inputProcessor.keyUp(Input.Keys.ENTER)
    }
    private fun click(stage: Stage, button: Button) {
        val at = button.localToStageCoordinates(Vector2(button.width / 2, button.height / 2))
        stage.viewport.project(at)
        val x = at.x.toInt(); val y = Gdx.graphics.height - at.y.toInt()
        Gdx.input.inputProcessor.touchDown(x, y, 0, Input.Buttons.LEFT)
        Gdx.input.inputProcessor.touchUp(x, y, 0, Input.Buttons.LEFT)
    }
    private fun capture(name: String) {
        val frame = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
        try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/end-turn-ui/$name.png"), frame, 6, true) }
        finally { frame.dispose() }
    }
    private fun local(assets: GameAssets) {
        val session = LocalGameSession.preview()
        val ui = MatchScreen(session, assets, ownsAssets = false)
        try {
            ui.resize(1600, 900); ui.show(); ui.render(0f)
            val button = ui.stage.root.findActor<Button>("local-end-turn")!!
            assertTrue(button.isDisabled); click(ui.stage, button); enter()
            assertEquals(1L, session.snapshot().turn().number())
            assertTrue(session.cast(AbilityRequest(pos("c2"), LeshyAbility.VINE, null)).isSuccess)
            ui.render(0f); assertTrue(button.isDisabled); click(ui.stage, button); enter()
            assertEquals(1L, session.snapshot().turn().number())
            capture("local-ability-only-disabled")
            assertTrue(session.move(pos("a2"), pos("a3")).isSuccess)
            ui.render(0f); assertFalse(button.isDisabled)
            click(ui.stage, button)
            assertEquals(2L, session.snapshot().turn().number())
            ui.render(0f); assertTrue(button.isDisabled); enter()
            assertEquals(2L, session.snapshot().turn().number())
            assertTrue(session.move(pos("a7"), pos("a6")).isSuccess)
            ui.render(0f); enter()
            assertEquals(3L, session.snapshot().turn().number())
        } finally { ui.dispose() }
    }
    private fun online(assets: GameAssets, sandbox: Boolean) {
        lateinit var incoming: (GameServerMessage) -> Unit
        val sent = mutableListOf<String>()
        val session = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, _ ->
            incoming = message
            object : OnlineGameTransport {
                override fun connect(url: String, onOpen: () -> Unit) = onOpen()
                override fun send(message: String) { sent.add(message) }
                override fun close() {}
                override fun close(finalMessage: String?) {}
            }
        }, sandbox = sandbox)
        var version = 0L
        fun snapshot(moved: Boolean, ability: Boolean = false, side: String = "WHITE", turn: Int = 1) {
            val back = listOf("ROOK", "KNIGHT", "BISHOP", "QUEEN", "KING", "BISHOP", "KNIGHT", "ROOK")
            val pieces = listOf(0, 1, 6, 7).flatMap { row ->
                (0..7).map { col ->
                    val body = if (row == 1 || row == 6) "PAWN" else back[col]
                    val color = if (row < 2) "WHITE" else "BLACK"
                    val rank = when {
                        col == 4 && row == 1 && (moved || turn > 1) -> 3
                        col == 4 && row == 6 && turn > 2 -> 4
                        else -> row
                    }
                    """{"id":${row * 8 + col + 1},"side":"$color","body":"$body","position":{"row":$rank,"column":$col}}"""
                }
            }
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"Snapshot","match_id":"end-ui",
                "state_version":${++version},"payload":{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"$side",
                "turn_number":$turn,"move_used":$moved,"ability_used":$ability,"pieces":[${pieces.joinToString()}],"events":[],
                "sandbox":{"enabled":true,"unlimited":true,"catalog":[{"body":"PAWN","title":"Пешка"}]},
                "clock":{"white_ns":272000000000,"black_ns":378000000000,"running_side":"$side"},"outcome":{"finished":false}}}"""))
        }
        fun ends() = sent.count { JsonReader().parse(it).getString("type") == "EndTurn" }
        val navigation = object : ScreenNavigation {
            override fun menu() {}; override fun heroes() {}; override fun localMatch() {}
            override fun sandbox() {}; override fun match(session: GameSession) {}
        }
        session.connect()
        incoming(GameProtocol.decode("""{"protocol_version":1,"type":"Authenticated","payload":{}}"""))
        snapshot(false)
        val ui = OnlineMatchScreen(assets, navigation, session)
        try {
            ui.resize(1600, 900); ui.show(); ui.render(0f)
            val button = ui.stage.root.findActor<Button>("online-end-turn")!!
            assertEquals(!sandbox, button.isDisabled)
            click(ui.stage, button); enter()
            assertEquals(if (sandbox) 2 else 0, ends())
            if (sandbox) return
            snapshot(false, ability = true); ui.render(0f)
            assertTrue(button.isDisabled); click(ui.stage, button); enter(); assertEquals(0, ends())
            capture("online-ability-only-disabled")
            snapshot(true); repeat(8) { ui.render(.05f) }; assertFalse(button.isDisabled)
            capture("online-move-enabled")
            click(ui.stage, button); assertEquals(1, ends())
            enter(); assertEquals(1, ends())
            repeat(3) { ui.render(.05f) }
            assertTrue(button.isDisabled)
            capture("online-pending")
            snapshot(false, side = "BLACK", turn = 2)
            repeat(7) { ui.render(.05f) }
            capture("online-black")
            click(ui.stage, button); enter(); assertEquals(1, ends())
            snapshot(false, turn = 3); ui.render(0f); enter(); assertEquals(1, ends())
            snapshot(true, turn = 3); ui.render(0f); enter(); assertEquals(2, ends())
        } finally { ui.dispose() }
    }
    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            override fun create() { assets = GameAssets() }
            override fun render() {
                try { local(assets); online(assets, false); online(assets, true) }
                catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("End turn smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("END_TURN_UI_OK: disabled before move and after ability; mouse and Enter after move; sandbox empty turns")
    }
}
