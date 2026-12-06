package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Dialog
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.mobachess.assets.GameAssets
import org.mobachess.screen.OnlineDraftScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.session.online.OnlineMatchPhase
import org.mobachess.transport.game.*

/** Опциональная настоящая GL-проверка: включается mobachess.draftUiSmoke=true. */
class OnlineDraftUiSmoke {
    @Test fun exitConfirmationPresenceReserveAndTerminalScreen() {
        assumeTrue(System.getProperty("mobachess.draftUiSmoke") == "true")
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            private var screen: OnlineDraftScreen? = null
            private var session: OnlineGameSession? = null
            override fun create() { assets = GameAssets() }
            override fun render() {
                try { checkFlow() } catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            private fun checkFlow() {
                var incoming: ((GameServerMessage) -> Unit)? = null
                var disconnect: ((String) -> Unit)? = null
                val sent = mutableListOf<String>()
                val transport = object : OnlineGameTransport {
                    override fun connect(url: String, onOpen: () -> Unit) = onOpen()
                    override fun send(message: String) { sent.add(message) }
                    override fun close() {}
                    override fun close(finalMessage: String?) { finalMessage?.let { sent.add(it) } }
                }
                val active = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, error ->
                    incoming = message; disconnect = error; transport
                })
                session = active
                var menus = 0
                val navigation = object : ScreenNavigation {
                    override fun menu() { menus++ }
                    override fun heroes() {}
                    override fun localMatch() {}
                    override fun sandbox() {}
                    override fun match(session: GameSession) {}
                }
                val ui = OnlineDraftScreen(assets, navigation, active)
                screen = ui
                ui.resize(1600, 900); ui.show()
                fun emit(type: String, payload: String, version: Long? = 8) {
                    incoming!!(GameProtocol.decode("""{"protocol_version":1,"type":"$type","match_id":"draft","state_version":$version,"payload":$payload}"""))
                }
                fun draw() { ui.render(1f / 60) }
                fun all(actor: Actor): List<Actor> = listOf(actor) + if (actor is Group) actor.children.flatMap(::all) else emptyList()
                fun button(text: String): TextButton = all(ui.stage.root).filterIsInstance<TextButton>().first { it.text.toString() == text && generateSequence<Actor>(it) { actor -> actor.parent }.all { actor -> actor.isVisible } }
                fun click(actor: Actor) { actor.fire(ChangeListener.ChangeEvent()) }
                fun screenshot(name: String) {
                    val pixmap = Pixmap.createFromFrameBuffer(0, 0, 1600, 900)
                    try { PixmapIO.writePNG(Gdx.files.absolute(System.getProperty("mobachess.draftUiCapture") + "/$name.png"), pixmap, -1, true) }
                    finally { pixmap.dispose() }
                }
                emit("Authenticated", "{}", null)
                emit("MatchFound", """{"side":"WHITE","rules_scope":"draft-v1","phase":"SELECTION"}""")
                emit("DraftSnapshot", """{"phase":"SELECTION","step":0,"viewer_side":"WHITE","expected":{"side":"WHITE","kind":"BAN"},
                  "catalog":[{"id":"ZEUS","display_name":"Зевс","role":"ROOK"}],"quotas":{"ROOK":1},"order":[{"side":"WHITE","kind":"BAN"}],
                  "bans":[],"rosters":{"WHITE":[],"BLACK":[]},"available_heroes":["ZEUS"],"assignments":[],"placement_targets":{},
                  "clocks":{"action_ms":0,"reserve_ms":{"WHITE":29000,"BLACK":60000},"preparation_ms":15000},"actions":[]}""")
                emit("DraftPresence", """{"player_side":"BLACK","connected":false,"reconnect_remaining_ms":29999}""")
                draw()
                assertTrue(all(ui.stage.root).filterIsInstance<Label>().any { it.text.contains("Запас • Белые") })
                assertTrue(all(ui.stage.root).filterIsInstance<Label>().any { it.text.contains("30 с") && it.text.contains("Соперник отключился") })
                screenshot("reserve-presence")
                // Кнопка художественного экрана открывает реальное модальное окно.
                click(button("Покинуть драфт")); draw()
                val confirmation = all(ui.stage.root).filterIsInstance<Dialog>().single()
                assertEquals(800f, confirmation.x + confirmation.width / 2, 1f)
                assertEquals(450f, confirmation.y + confirmation.height / 2, 1f)
                assertFalse(sent.any { JsonReader().parse(it).getString("type") == "Resign" })
                screenshot("exit-confirmation")
                click(button("Остаться")); draw()
                assertEquals(0, menus)
                // Escape предлагает ту же отмену и ждёт серверного terminal event.
                Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE); draw()
                click(button("Отменить драфт")); draw()
                assertEquals(1, sent.count { JsonReader().parse(it).getString("type") == "Resign" })
                assertEquals(0, menus)
                assertTrue(active.draftResignPending)
                emit("MatchCancelled", """{"reason":"DRAFT_RESIGNED","player_side":"WHITE"}""", 9)
                draw()
                assertEquals(OnlineMatchPhase.CANCELLED, active.matchPhase)
                assertFalse(all(ui.stage.root).any { it is Dialog })
                screenshot("cancelled")
                click(button("В меню")); assertEquals(1, menus)
                ui.dispose(); screen = null
                // Технический выход при собственной потере связи не отправляет Resign.
                val second = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, error ->
                    incoming = message; disconnect = error; transport
                })
                session = second
                val disconnectedUi = OnlineDraftScreen(assets, navigation, second)
                screen = disconnectedUi
                disconnectedUi.resize(1600, 900); disconnectedUi.show()
                emit("Authenticated", "{}", null)
                emit("MatchFound", """{"side":"WHITE","rules_scope":"draft-v1","phase":"SELECTION"}""")
                disconnect!!("Connection closed (1006)")
                disconnectedUi.render(1f / 60)
                Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE)
                val exit = all(disconnectedUi.stage.root).filterIsInstance<TextButton>().first { it.text.toString() == "В меню" }
                click(exit)
                assertEquals(2, menus)
                assertEquals(1, sent.count { JsonReader().parse(it).getString("type") == "Resign" })
            }
            override fun dispose() { screen?.dispose(); session?.close(); assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Draft UI smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
    }
}
