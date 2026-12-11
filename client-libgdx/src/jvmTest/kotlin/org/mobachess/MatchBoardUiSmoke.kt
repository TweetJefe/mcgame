package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.mobachess.assets.GameAssets
import org.mobachess.render.BoardCoordinatesRenderer
import org.mobachess.render.BoardGeometry
import org.mobachess.screen.MatchScreen
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.LocalGameSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.OnlineGameTransport

/** Скрытая GL-проверка реального игрового экрана: mobachess.boardUiSmoke=true. */
class MatchBoardUiSmoke {
    @Test fun coordinatesAndMenuWorkInBothOrientationsWithoutClickThrough() {
        assumeTrue(System.getProperty("mobachess.boardUiSmoke") == "true")
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            override fun create() { assets = GameAssets() }
            override fun render() {
                try { checkFlow() } catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            private fun checkFlow() {
                var menus = 0
                val navigation = object : ScreenNavigation {
                    override fun menu() { menus++ }
                    override fun heroes() {}
                    override fun localMatch() {}
                    override fun sandbox() {}
                    override fun match(session: GameSession) {}
                }
                checkFontRestoration()
                for ((side, sandbox) in listOf("WHITE" to false, "BLACK" to false, "WHITE" to true)) {
                    var incoming: ((GameServerMessage) -> Unit)? = null
                    val sent = mutableListOf<String>()
                    val transport = object : OnlineGameTransport {
                        override fun connect(url: String, onOpen: () -> Unit) = onOpen()
                        override fun send(message: String) { sent.add(message) }
                        override fun close() {}
                        override fun close(finalMessage: String?) { finalMessage?.let(sent::add) }
                    }
                    val session = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, _ ->
                        incoming = message; transport
                    }, sandbox = sandbox)
                    session.connect()
                    fun emit(type: String, payload: String, version: Long? = 1) {
                        incoming!!(GameProtocol.decode("""{"protocol_version":1,"type":"$type","request_id":null,"match_id":"board","state_version":$version,"payload":$payload}"""))
                    }
                    emit("Authenticated", "{}", null)
                    emit("Snapshot", snapshot(side))
                    val ui = OnlineMatchScreen(assets, navigation, session)
                    try {
                        ui.resize(1600, 900); ui.show(); ui.render(0f)
                        val selectedId = if (side == "WHITE") 1 else 64
                        session.select(selectedId); ui.render(0f)
                        val suffix = if (sandbox) "sandbox" else side.lowercase()
                        capture("online-$suffix")
                        val menu = requireNotNull(ui.stage.root.findActor<TextButton>("online-menu"))
                        assertEquals("Меню", menu.text.toString())
                        val pause = requireNotNull(ui.stage.root.findActor<Actor>("online-pause-menu"))
                        assertFalse(pause.isVisible)
                        assertEquals("selected before menu $suffix", selectedId, session.selectedPiece)
                        val before = sent.toList()
                        click(menu); ui.render(0f)
                        assertTrue(pause.isVisible)
                        assertEquals(0, menus)
                        assertEquals(before, sent)
                        assertEquals("selected after opening menu $suffix", selectedId, session.selectedPiece)
                        capture("menu-$suffix")
                        val geometry = BoardGeometry().apply { flipped = side == "BLACK" && !sandbox }
                        val row = if (side == "WHITE") 1 else 6
                        val square = geometry.anchor(model.Position(row, 7))
                        val screenPoint = ui.viewport.project(Vector2(square.x, square.y))
                        val y = 900 - screenPoint.y.toInt()
                        Gdx.input.inputProcessor.touchDown(screenPoint.x.toInt(), y, 0, Input.Buttons.LEFT)
                        Gdx.input.inputProcessor.touchUp(screenPoint.x.toInt(), y, 0, Input.Buttons.LEFT)
                        assertEquals("selected after board click $suffix", selectedId, session.selectedPiece)
                        assertTrue(pause.isVisible)
                        Gdx.input.inputProcessor.touchDown(screenPoint.x.toInt(), y, 0, Input.Buttons.RIGHT)
                        Gdx.input.inputProcessor.touchUp(screenPoint.x.toInt(), y, 0, Input.Buttons.RIGHT)
                        assertEquals("selected after right click $suffix", selectedId, session.selectedPiece)
                        click(requireNotNull(ui.stage.root.findActor<Actor>("online-end-turn")))
                        Gdx.input.inputProcessor.keyDown(Input.Keys.Q)
                        Gdx.input.inputProcessor.keyDown(Input.Keys.W)
                        assertEquals(selectedId, session.selectedPiece)
                        assertNull(session.selectedAbility)
                        assertEquals(before, sent)
                        Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE)
                        assertFalse(pause.isVisible)
                        Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE)
                        assertTrue(pause.isVisible)
                        assertSame(pause, ui.stage.root.findActor<Actor>("online-pause-menu"))
                        click(requireNotNull(ui.stage.root.findActor<Actor>("online-pause-close")))
                        assertFalse(pause.isVisible)
                        if (sandbox) {
                            click(requireNotNull(ui.stage.root.findActor<Actor>("online-sandbox-editor")))
                            assertTrue(requireNotNull(ui.stage.root.findActor<Actor>("online-sandbox-panel")).isVisible)
                            click(menu)
                            assertTrue(pause.isVisible)
                            assertFalse(requireNotNull(ui.stage.root.findActor<Actor>("online-sandbox-panel")).isVisible)
                        } else {
                            click(requireNotNull(ui.stage.root.findActor<Actor>("online-shop-open")))
                            assertTrue(requireNotNull(ui.stage.root.findActor<Actor>("online-shop")).isVisible)
                            click(menu)
                            assertTrue(pause.isVisible)
                            assertFalse(requireNotNull(ui.stage.root.findActor<Actor>("online-shop")).isVisible)
                        }
                        assertEquals(0, menus)
                        assertFalse(sent.any { it.contains("\"type\":\"Resign\"") })
                    } finally { ui.dispose() }
                }
                val local = MatchScreen(LocalGameSession.preview(), assets, false, navigation)
                try {
                    local.resize(1600, 900); local.show(); local.render(0f)
                    capture("local-white")
                    Gdx.input.inputProcessor.keyDown(Input.Keys.F); local.render(0f)
                    capture("local-black")
                    val menu = requireNotNull(local.stage.root.findActor<TextButton>("local-menu"))
                    assertEquals("Меню", menu.text.toString())
                    click(menu)
                    assertEquals(0, menus)
                    assertTrue(local.stage.root.findActor<Actor>("local-pause-menu").isVisible)
                    local.render(0f)
                    click(local.stage.root.findActor<Actor>("local-leave-menu"))
                    assertEquals(1, menus)
                } finally { local.dispose() }
            }
            private fun checkFontRestoration() {
                val batch = SpriteBatch()
                val font = assets.small
                val baseScaleX = font.data.scaleX
                val baseScaleY = font.data.scaleY
                font.data.setScale(1.2f, .9f)
                font.color = Color(.2f, .4f, .6f, .8f)
                batch.setColor(.7f, .6f, .5f, .4f)
                val packed = batch.packedColor
                val fontColor = Color(font.color)
                batch.projectionMatrix = Matrix4().setToOrtho2D(0f, 0f, 1600f, 900f)
                batch.begin(); BoardCoordinatesRenderer(assets).draw(batch, BoardGeometry()); batch.end()
                assertEquals(1.2f, font.data.scaleX, 0f)
                assertEquals(.9f, font.data.scaleY, 0f)
                assertEquals(fontColor, font.color)
                assertEquals(packed, batch.packedColor, 0f)
                font.data.setScale(baseScaleX, baseScaleY); font.color = Color.WHITE
                batch.dispose()
            }
            private fun snapshot(side: String): String {
                val bodies = listOf("ROOK", "KNIGHT", "BISHOP", "QUEEN", "KING", "BISHOP", "KNIGHT", "ROOK")
                val pieces = listOf(0, 1, 6, 7).flatMap { row -> (0..7).map { col ->
                    val body = if (row == 1 || row == 6) "PAWN" else bodies[col]
                    val hero = when (row to col) { 0 to 0 -> "PUDGE"; 0 to 2 -> "LUMESHARD"; 7 to 7 -> "SHIVA"; 6 to 5 -> "CHRONOMLIN"; else -> null }
                    val heroJson = hero?.let { ",\"hero_id\":\"$it\"" } ?: ""
                    """{"id":${row * 8 + col + 1},"side":"${if (row < 2) "WHITE" else "BLACK"}","body":"$body","position":{"row":$row,"column":$col}$heroJson}"""
                } }.joinToString(",")
                return """{"phase":"ACTIVE","viewer_side":"$side","active_side":"$side","turn_number":1,"move_used":false,"sandbox":{"enabled":true,"unlimited":true,"catalog":[{"body":"PAWN","title":"Пешка"}]},"pieces":[$pieces],"items":{"catalog":[{"item_id":"BRANCH","name":"Ветка","price":1,"targeted":true}],"inventories":[{"piece_id":1,"slots":[null,null,null]},{"piece_id":64,"slots":[null,null,null]}]},"clock":{"white_ns":99000000000,"black_ns":99000000000,"running_side":"$side"},"outcome":{"finished":false}}"""
            }
            private fun click(actor: Actor) {
                val position = actor.localToStageCoordinates(Vector2(actor.width / 2f, actor.height / 2f))
                actor.stage.stageToScreenCoordinates(position)
                val input = Gdx.input.inputProcessor
                input.touchDown(position.x.toInt(), position.y.toInt(), 0, Input.Buttons.LEFT)
                input.touchUp(position.x.toInt(), position.y.toInt(), 0, Input.Buttons.LEFT)
            }
            private fun capture(name: String) {
                val image = Pixmap.createFromFrameBuffer(0, 0, 1600, 900)
                try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/board-ui/$name.png"), image, 6, true) }
                finally { image.dispose() }
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Board coordinates and menu smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
    }
}