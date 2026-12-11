package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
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
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.utils.JsonReader
import model.Position
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.OnlineSquare
import org.mobachess.render.BoardGeometry
import org.mobachess.screen.MatchMenuView
import org.mobachess.screen.MatchScreen
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.LocalGameSession
import org.mobachess.session.LocalSandboxSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.OnlineGameTransport

/** GL-проверка модального меню, реального ввода и живого fake-server clock без сети. */
object MatchMenuUiSmoke {
    private class Navigation : ScreenNavigation {
        var menus = 0
        override fun menu() { menus++ }
        override fun heroes() {}
        override fun localMatch() {}
        override fun sandbox() {}
        override fun match(session: GameSession) {}
    }
    private fun key(code: Int) {
        Gdx.input.inputProcessor.keyDown(code)
        Gdx.input.inputProcessor.keyUp(code)
    }
    private fun click(stage: Stage, name: String) {
        val actor = stage.root.findActor<Actor>(name) ?: error("Missing $name")
        val p = actor.localToStageCoordinates(Vector2(actor.width / 2f, actor.height / 2f))
        stage.stageToScreenCoordinates(p)
        pointer(p, Input.Buttons.LEFT)
    }
    private fun pointer(p: Vector2, button: Int) {
        Gdx.input.inputProcessor.touchDown(p.x.toInt(), p.y.toInt(), 0, button)
        Gdx.input.inputProcessor.touchUp(p.x.toInt(), p.y.toInt(), 0, button)
    }
    private fun capture(ui: Screen, name: String, width: Int = 1600, height: Int = 900) {
        val buffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
        try {
            HdpiUtils.setMode(HdpiMode.Pixels)
            buffer.begin(); ui.resize(width, height); ui.render(.05f)
            val image = Pixmap.createFromFrameBuffer(0, 0, width, height)
            try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/match-menu/$name.png"), image, 6, true) }
            finally { image.dispose(); buffer.end() }
        } finally { buffer.dispose(); HdpiUtils.setMode(HdpiMode.Logical); ui.resize(1600, 900); ui.render(0f) }
    }
    private fun snapshot(whiteNs: Long = 99000000000): String {
        val bodies = listOf("ROOK", "KNIGHT", "BISHOP", "QUEEN", "KING", "BISHOP", "KNIGHT", "ROOK")
        val pieces = listOf(0, 1, 6, 7).flatMap { row -> (0..7).map { col ->
            val body = if (row == 1 || row == 6) "PAWN" else bodies[col]
            val hero = when (row to col) { 0 to 0 -> "PUDGE"; 0 to 2 -> "LUMESHARD"; 7 to 7 -> "SHIVA"; 6 to 5 -> "CHRONOMLIN"; else -> null }
            val heroJson = hero?.let { ",\"hero_id\":\"$it\"" } ?: ""
            """{"id":${row * 8 + col + 1},"side":"${if (row < 2) "WHITE" else "BLACK"}","body":"$body","position":{"row":$row,"column":$col}$heroJson}"""
        } }.joinToString(",")
        return """{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":true,
            "sandbox":{"enabled":true,"unlimited":true,"catalog":[{"body":"PAWN","title":"Пешка"}]},"pieces":[$pieces],
            "clock":{"white_ns":$whiteNs,"black_ns":99000000000,"running_side":"WHITE"},"outcome":{"finished":false}}"""
    }
    private fun online(assets: GameAssets, sandbox: Boolean) {
        lateinit var incoming: (GameServerMessage) -> Unit
        val sent = mutableListOf<String>()
        var connects = 0
        val nav = Navigation()
        val session = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, _ ->
            incoming = message
            object : OnlineGameTransport {
                override fun connect(url: String, onOpen: () -> Unit) { connects++; onOpen() }
                override fun send(message: String) { sent.add(message) }
                override fun close() {}
                override fun close(finalMessage: String?) {}
            }
        }, sandbox = sandbox)
        fun emit(type: String, payload: String, requestId: String? = null) {
            val request = requestId?.let { "\"$it\"" } ?: "null"
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"$type","request_id":$request,"match_id":"menu-ui","state_version":1,"payload":$payload}"""))
        }
        session.connect(); emit("Authenticated", "{}"); emit("Snapshot", snapshot())
        val ui = OnlineMatchScreen(assets, nav, session)
        try {
            ui.resize(1600, 900); ui.show(); ui.render(0f)
            session.select(9)
            click(ui.stage, "online-menu"); ui.render(0f)
            val menu = ui.stage.root.findActor<MatchMenuView>("online-pause-menu")!!
            assertTrue(menu.isVisible)
            assertEquals("online-pause-close", ui.stage.keyboardFocus.name)
            assertNull(menu.findActor("online-settings"))
            val before = sent.toList()
            val board = BoardGeometry().anchor(Position(1, 7))
            val boardPoint = ui.stage.stageToScreenCoordinates(Vector2(board.x, board.y))
            pointer(boardPoint, Input.Buttons.LEFT); pointer(boardPoint, Input.Buttons.RIGHT)
            listOf(Input.Keys.F, Input.Keys.Q, Input.Keys.W).forEach(::key)
            assertEquals(9, session.selectedPiece); assertEquals(before, sent)
            key(Input.Keys.TAB)
            assertEquals("online-promotion-queen", ui.stage.keyboardFocus.name)
            key(Input.Keys.ENTER); ui.render(0f)
            assertEquals("QUEEN", menu.promotionBody); assertEquals(before, sent)
            click(ui.stage, "online-promotion-knight"); ui.render(0f)
            assertEquals("KNIGHT", menu.promotionBody)
            assertTrue(menu.findActor<TextButton>("online-promotion-knight").isChecked)
            emit("Snapshot", snapshot(92000000000)); ui.render(0f)
            assertTrue(menu.isVisible)
            assertEquals(92000000000, session.state!!.clock.whiteNs)
            assertTrue(ui.stage.root.findActor<Label>("online-clocks").text.toString().contains("1:32"))
            if (!sandbox) {
                capture(ui, "online-1600x900")
                capture(ui, "online-retina-3200x1800", 3200, 1800)
                capture(ui, "online-4k-3840x2160", 3840, 2160)
                capture(ui, "online-narrow-1100x900", 1100, 900)
                capture(ui, "online-wide-2100x900", 2100, 900)
                repeat(12) {
                    key(Input.Keys.TAB)
                    assertTrue(generateSequence(ui.stage.keyboardFocus) { it.parent }.any { it === menu })
                }
                val resigns = sent.count { JsonReader().parse(it).getString("type") == "Resign" }
                click(ui.stage, "online-resign"); ui.render(0f)
                assertEquals("online-resign-cancel", ui.stage.keyboardFocus.name)
                capture(ui, "resign-confirmation")
                key(Input.Keys.ESCAPE); ui.render(0f)
                assertTrue(menu.isVisible); assertNull(menu.findActor("online-resign-confirm"))
                assertEquals(resigns, sent.count { JsonReader().parse(it).getString("type") == "Resign" })
                click(ui.stage, "online-resign"); ui.render(0f)
                click(ui.stage, "online-resign-confirm"); ui.render(0f)
                assertEquals(resigns + 1, sent.count { JsonReader().parse(it).getString("type") == "Resign" })
            } else {
                assertNull(menu.findActor("online-resign"))
                capture(ui, "online-sandbox")
            }
            menu.open(); ui.render(0f)
            key(Input.Keys.ENTER)
            assertFalse(menu.isVisible); assertNull(ui.stage.keyboardFocus)
            assertFalse(sent.drop(before.size).any { JsonReader().parse(it).getString("type") == "EndTurn" })
            // Подпись изменена, wire ID выбранного превращения доходит до MovePiece.
            session.select(9)
            val query = JsonReader().parse(sent.last())
            emit("Targets", """{"piece_id":9,"targets":[{"row":7,"column":0}]}""", query.getString("request_id"))
            assertEquals(listOf(OnlineSquare(7, 0)), session.targets)
            val promotionPoint = BoardGeometry().anchor(Position(7, 0))
            pointer(ui.stage.stageToScreenCoordinates(Vector2(promotionPoint.x, promotionPoint.y)), Input.Buttons.LEFT)
            assertEquals("KNIGHT", JsonReader().parse(sent.last()).get("payload").getString("promotion"))
            key(Input.Keys.ESCAPE); assertTrue(menu.isVisible)
            key(Input.Keys.ESCAPE); assertFalse(menu.isVisible)
            click(ui.stage, "online-menu"); ui.render(0f)
            click(ui.stage, "online-reconnect")
            assertEquals(2, connects); assertFalse(menu.isVisible)
            emit("Authenticated", "{}"); emit("Snapshot", snapshot(85000000000)); ui.render(0f)
            click(ui.stage, "online-menu"); ui.render(0f)
            click(ui.stage, "online-leave-menu"); assertEquals(1, nav.menus)
        } finally { ui.dispose() }
    }
    private fun local(assets: GameAssets, sandbox: Boolean) {
        val nav = Navigation()
        val session = if (sandbox) LocalSandboxSession() else LocalGameSession.preview()
        val ui = MatchScreen(session, assets, false, nav)
        try {
            ui.resize(1600, 900); ui.show(); ui.render(0f)
            if (!sandbox) assertTrue(session.move(Position(1, 0), Position(2, 0)).isSuccess)
            ui.render(0f)
            click(ui.stage, if (sandbox) "sandbox-menu" else "local-menu"); ui.render(0f)
            val menu = ui.stage.root.findActor<MatchMenuView>("local-pause-menu")!!
            assertTrue(menu.isVisible); assertEquals(0, nav.menus)
            val version = session.snapshot().version()
            val p = BoardGeometry().anchor(Position(1, 0))
            pointer(ui.stage.stageToScreenCoordinates(Vector2(p.x, p.y)), Input.Buttons.LEFT)
            listOf(Input.Keys.F, Input.Keys.Q, Input.Keys.W).forEach(::key)
            assertEquals(version, session.snapshot().version())
            capture(ui, if (sandbox) "local-sandbox" else "local-menu")
            key(Input.Keys.ENTER); assertFalse(menu.isVisible)
            assertEquals(version, session.snapshot().version())
            key(Input.Keys.ESCAPE); ui.render(0f); assertTrue(menu.isVisible)
            click(ui.stage, "local-leave-menu"); assertEquals(1, nav.menus)
        } finally { ui.dispose() }
    }
    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            lateinit var assets: GameAssets
            override fun create() { assets = GameAssets() }
            override fun render() {
                try { online(assets, false); online(assets, true); local(assets, false); local(assets, true) }
                catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Cursed Grid match menu smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("MATCH_MENU_UI_OK: online/local/sandbox, modal pointer+keyboard, Tab/Enter/Esc, promotion wire ID, confirmation, reconnect, leave, live clock, narrow/wide GL")
    }
}
