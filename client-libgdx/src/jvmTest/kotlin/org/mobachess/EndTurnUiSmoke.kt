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
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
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
            click(ui.stage, ui.stage.root.findActor("capture-bag"))
            repeat(6) { ui.render(.05f) }
            assertTrue(ui.stage.root.findActor<Table>("loss-window").isVisible)
            click(ui.stage, ui.stage.root.findActor("loss-return"))
            assertFalse(ui.stage.root.findActor<Table>("loss-window").isVisible)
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
        fun snapshot(moved: Boolean, ability: Boolean = false, side: String = "WHITE", turn: Int = 1,
                     lost: List<Int> = emptyList()) {
            val back = listOf("ROOK", "KNIGHT", "BISHOP", "QUEEN", "KING", "BISHOP", "KNIGHT", "ROOK")
            val pieces = listOf(0, 1, 6, 7).flatMap { row ->
                (0..7).filter { row * 8 + it + 1 !in lost }.map { col ->
                    val id = row * 8 + col + 1
                    val body = if (row == 1 || row == 6) "PAWN" else back[col]
                    val color = if (row < 2) "WHITE" else "BLACK"
                    val onD5 = id == 52 && turn >= 4 || id == 13 && 52 in lost || id == 60 && 13 in lost
                    val rank = when {
                        onD5 -> 4
                        col == 4 && row == 1 && (moved || turn > 1) -> 3
                        col == 4 && row == 6 && turn > 2 -> 4
                        else -> row
                    }
                    val file = if (onD5) 3 else col
                    val hero = when (id) { 11 -> "LESHY"; 62 -> "GINSENG"; else -> null }
                    val identity = hero?.let { ""","hero_id":"$it"""" }.orEmpty()
                    """{"id":$id,"side":"$color","body":"$body","position":{"row":$rank,"column":$file}$identity}"""
                }
            }
            val captures = lost.mapIndexed { i, id ->
                when (id) {
                    52 -> """{"id":$i,"kind":"MOVE","turn_number":5,"actor_id":13,"target_id":52,
                        "from_position":{"row":3,"column":4},"to_position":{"row":4,"column":3}}"""
                    13 -> """{"id":$i,"kind":"MOVE","turn_number":6,"actor_id":60,"target_id":13,
                        "from_position":{"row":7,"column":3},"to_position":{"row":4,"column":3}}"""
                    else -> """{"id":$i,"kind":"CAPTURE","turn_number":4,"target_id":$id}"""
                }
            }
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"Snapshot","match_id":"end-ui",
                "state_version":${++version},"payload":{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"$side",
                "turn_number":$turn,"move_used":$moved,"ability_used":$ability,"pieces":[${pieces.joinToString()}],"events":[${captures.joinToString()}],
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
            val initial = listOf(9, 11, 2, 49, 50, 51, 57, 58, 62, 64)
            snapshot(false, side = "BLACK", turn = 4, lost = initial)
            repeat(24) { ui.render(.05f) }
            var frame = 0
            fun advance(n: Int) = repeat(n) {
                ui.render(.05f)
                if (System.getenv("MOBACHESS_BAG_FRAMES") == "true") capture("bag-frame-${frame++}")
            }
            snapshot(false, turn = 5, lost = initial)
            advance(8)
            snapshot(true, turn = 5, lost = initial + 52)
            advance(16)
            capture("bag-flight")
            advance(12)
            snapshot(false, side = "BLACK", turn = 6, lost = initial + 52)
            advance(8)
            snapshot(true, side = "BLACK", turn = 6, lost = initial + 52 + 13)
            advance(30)
            capture("bag-board")
            val window = ui.stage.root.findActor<Table>("loss-window")
            click(ui.stage, ui.stage.root.findActor("capture-bag"))
            advance(7)
            assertTrue(window.isVisible)
            assertEquals("4", window.findActor<Label>("loss-count-WHITE").text.toString())
            assertEquals("8", window.findActor<Label>("loss-count-BLACK").text.toString())
            capture("bag-open")
            snapshot(true, turn = 7, lost = initial + 52 + 13)
            ui.render(0f)
            assertFalse(button.isDisabled)
            enter(); click(ui.stage, button); assertEquals(2, ends())
            assertTrue(window.isVisible)
            Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE)
            assertFalse(window.isVisible)
            click(ui.stage, ui.stage.root.findActor("capture-bag"))
            repeat(7) { ui.render(.05f) }
            click(ui.stage, ui.stage.root.findActor("loss-close"))
            assertFalse(window.isVisible)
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
