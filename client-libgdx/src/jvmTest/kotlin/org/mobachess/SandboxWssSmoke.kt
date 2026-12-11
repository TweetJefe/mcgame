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
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.OnlineSide
import org.mobachess.match.state.OnlineSquare
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.online.OnlineGameSession
import java.util.concurrent.TimeUnit

/** Настоящий Python WSS, OnlineGameSession, ввод Scene2D и отрисовка принятой очистки. */
object SandboxWssSmoke {
    @JvmStatic fun main(args: Array<String>) {
        val endpoint = requireNotNull(System.getProperty("mobachess.sandboxUrl")) { "Pass -PsandboxUrl=wss://localhost:port/ws/sandbox" }
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            private lateinit var session: OnlineGameSession
            private lateinit var ui: OnlineMatchScreen
            private var step = 0
            private var version = -1L
            private var oldIds = emptySet<Int>()
            private val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(40)
            override fun create() {
                assets = GameAssets()
                session = OnlineGameSession(endpoint, "alice-local", { Gdx.app.postRunnable(it) }, sandbox = true)
                val navigation = object : ScreenNavigation {
                    override fun menu() {}
                    override fun heroes() {}
                    override fun localMatch() {}
                    override fun sandbox() {}
                    override fun match(session: GameSession) {}
                }
                ui = OnlineMatchScreen(assets, navigation, session)
                ui.resize(1600, 900); ui.show(); session.connect()
            }
            override fun render() {
                try {
                    ui.render(Gdx.graphics.deltaTime)
                    check(System.nanoTime() < deadline) { "WSS smoke timeout at step=$step: ${session.status}" }
                    advance()
                } catch (error: Throwable) { failure = error; Gdx.app.exit() }
            }
            private fun advance() {
                val state = session.state ?: return
                if (!session.connected) return
                when (step) {
                    0 -> {
                        check(state.pieces.size == 2) { "Use an isolated local server, not an existing sandbox" }
                        version = state.version
                        val rook = session.sandboxState!!.catalog.first { it.body == "ROOK" && it.heroId == "PUDGE" }
                        check(session.sandboxPlace(rook, OnlineSide.WHITE, OnlineSquare(3,3))); step++
                    }
                    1 -> if (!session.sandboxEditorPending && state.version > version) {
                        check(state.pieces.size == 3)
                        version = state.version
                        val pawn = session.sandboxState!!.catalog.first { it.body == "PAWN" && it.heroId == null }
                        check(session.sandboxPlace(pawn, OnlineSide.BLACK, OnlineSquare(5,2))); step++
                    }
                    2 -> if (!session.sandboxEditorPending && state.version > version) {
                        check(state.pieces.size == 4)
                        version = state.version
                        val king = state.pieces.first { it.body == "KING" && it.side == OnlineSide.WHITE }
                        session.select(king.id)
                        check(session.buyItem(king.id, "WITHERED_BRANCH")); step++
                    }
                    3 -> if (!session.buyPending && state.version > version) {
                        val king = state.pieces.first { it.body == "KING" && it.side == OnlineSide.WHITE }
                        session.select(king.id)
                        check(session.selectItem(0)); step++
                    }
                    4 -> if (!session.targetsPending) {
                        version = state.version
                        check(session.useSelectedItem(OnlineSquare(1,1))); step++
                    }
                    5 -> if (state.version > version) {
                        check(state.items.branches.size == 1)
                        version = state.version
                        check(session.sandboxResetResources()); step++
                    }
                    6 -> if (!session.sandboxEditorPending && state.version > version) {
                        check(state.pieces.size == 4 && state.items.branches.size == 1)
                        version = state.version
                        session.endTurn(); step++
                    }
                    7 -> if (state.version > version) {
                        check(state.viewerSide == OnlineSide.BLACK)
                        version = state.version
                        oldIds = state.pieces.map { it.id }.toSet()
                        capture("before")
                        click("online-sandbox-editor"); step++
                    }
                    8 -> {
                        check(ui.stage.root.findActor<Actor>("online-sandbox-panel").isVisible)
                        click("sandbox-clear")
                        check(session.sandboxEditorPending)
                        check(session.state!!.version == version && session.state!!.pieces.size == 4)
                        step++
                    }
                    9 -> if (!session.sandboxEditorPending && state.version > version) {
                        check(state.pieces.size == 2 && state.pieces.all { it.body == "KING" })
                        check(state.pieces.none { it.id in oldIds })
                        check(state.pieces.map { it.position }.toSet() == setOf(OnlineSquare(0,0), OnlineSquare(7,7)))
                        check(state.items.branches.isEmpty() && state.items.sights.isEmpty())
                        check(state.viewerSide == OnlineSide.BLACK)
                        check(state.economy.whiteHalves == 2000 && state.economy.blackHalves == 2000)
                        check(session.sandboxEditorStatus == "Доска очищена. Остались два короля.")
                        capture("confirmed-editor")
                        click("sandbox-close"); step++
                    }
                    10 -> {
                        capture("after")
                        println("SANDBOX_WSS_UI_OK: actual Python WSS; pieces 2→4→2; branch removed; black side preserved; clear version $version→${state.version}; receipt and snapshot confirmed")
                        Gdx.app.exit(); step++
                    }
                }
            }
            private fun click(id: String) {
                val actor = requireNotNull(ui.stage.root.findActor<TextButton>(id)) { "Missing button $id" }
                check(!actor.isDisabled)
                val at = actor.localToStageCoordinates(Vector2(actor.width/2, actor.height/2))
                ui.stage.viewport.project(at)
                val x = at.x.toInt(); val y = Gdx.graphics.height-at.y.toInt()
                Gdx.input.inputProcessor.touchDown(x,y,0,Input.Buttons.LEFT)
                Gdx.input.inputProcessor.touchUp(x,y,0,Input.Buttons.LEFT)
            }
            private fun capture(name: String) {
                val frame = Pixmap.createFromFrameBuffer(0,0,Gdx.graphics.backBufferWidth,Gdx.graphics.backBufferHeight)
                try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/sandbox-wss/$name.png"),frame,6,true) }
                finally { frame.dispose() }
            }
            override fun dispose() { ui.dispose(); assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Sandbox WSS smoke"); setWindowedMode(1600,900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
    }
}
