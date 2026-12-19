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
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.OnlineGameTransport

/** Проверяем независимые клики в слотах и продажу через настоящий Stage. */
object EbisuCatchUiSmoke {
    private fun click(stage: Stage, button: Button) {
        val at = button.localToStageCoordinates(Vector2(button.width / 2, button.height / 2))
        stage.viewport.project(at)
        val x = at.x.toInt(); val y = Gdx.graphics.height - at.y.toInt()
        Gdx.input.inputProcessor.touchDown(x, y, 0, Input.Buttons.LEFT)
        Gdx.input.inputProcessor.touchUp(x, y, 0, Input.Buttons.LEFT)
    }
    private fun capture(name: String) {
        val frame = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
        try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/ebisu-catch-ui/$name.png"), frame, 6, true) }
        finally { frame.dispose() }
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
        fun snapshot(version: Int, full: Boolean) {
            val slots = if (full) """["WITHERED_BRANCH","PIRATES_SIGHT","GINSENGS_ROOT"]""" else "[null,null,null]"
            val event = if (version == 1) "" else """{"id":2,"kind":"MECHANIC_EFFECT","actor_id":2,"turn_number":1,
                "move_used":false,"effect_type":"ebisu.luck","effect_attributes":{"choice":"true",
                "reel_0":"WITHERED_BRANCH","reel_1":"PIRATES_SIGHT","reel_2":"GINSENGS_ROOT"}}"""
            val offer = if (version == 1) "" else ""","offer":{"piece_id":2,"sale_gold":2,"can_take":${!full},
                "items":["WITHERED_BRANCH","PIRATES_SIGHT","GINSENGS_ROOT"]}"""
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"Snapshot","match_id":"catch-ui",
                "state_version":$version,"payload":{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE",
                "turn_number":1,"move_used":true,"ability_used":true,"events":[$event],
                "pieces":[{"id":2,"side":"WHITE","body":"ROOK","hero_id":"PUDGE","position":{"row":3,"column":3}}],
                "items":{"catalog":[{"item_id":"WITHERED_BRANCH","name":"Branch","price":2,"targeted":true},
                  {"item_id":"PIRATES_SIGHT","name":"Sight","price":3,"targeted":true},
                  {"item_id":"GINSENGS_ROOT","name":"Root","price":7,"targeted":false}],
                  "inventories":[{"piece_id":2,"slots":$slots}]$offer},
                "sandbox":{"enabled":true,"unlimited":true,"catalog":[{"body":"PAWN","title":"Пешка"}]},
                "clock":{"white_ns":99000000000,"black_ns":99000000000},"outcome":{"finished":false}}}"""))
        }
        val navigation = object : ScreenNavigation {
            override fun menu() {}; override fun heroes() {}; override fun localMatch() {}
            override fun sandbox() {}; override fun match(session: GameSession) {}
        }
        session.connect()
        incoming(GameProtocol.decode("""{"protocol_version":1,"type":"Authenticated","payload":{}}"""))
        snapshot(1, false)
        val ui = OnlineMatchScreen(assets, navigation, session)
        try {
            ui.resize(1600, 900); ui.show(); ui.render(0f)
            snapshot(2, sandbox)
            ui.render(.1f)
            fun button(id: String) = ui.stage.root.findActor<Button>(id)
            assertNull(button("online-sell-catch"))
            assertFalse(session.canEndTurn())
            repeat(34) { ui.render(.1f) }
            val sell = requireNotNull(button("online-sell-catch"))
            val second = requireNotNull(button("online-catch-item-1"))
            assertEquals(sandbox, second.isDisabled)
            capture(if (sandbox) "full" else "choose")
            val before = sent.size
            click(ui.stage, second)
            if (sandbox) assertEquals(before, sent.size)
            click(ui.stage, sell)
            assertEquals(before + 1, sent.size)
            val command = JsonReader().parse(sent.last())
            assertEquals("ResolveItemOffer", command.getString("type"))
            assertEquals(if (sandbox) "SELL" else "PIRATES_SIGHT", command.get("payload").getString("choice"))
        } finally { ui.dispose() }
    }
    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            override fun create() { assets = GameAssets() }
            override fun render() {
                try { online(assets, false); online(assets, true) }
                catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Ebisu catch"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("EBISU_CATCH_UI_OK")
    }
}
