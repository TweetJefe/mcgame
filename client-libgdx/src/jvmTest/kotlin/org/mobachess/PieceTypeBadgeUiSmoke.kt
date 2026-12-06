package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Preferences
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.CastFlashTimeline
import org.mobachess.presentation.MatchController
import org.mobachess.presentation.PieceDragState
import org.mobachess.render.BoardGeometry
import org.mobachess.render.MatchRenderer
import org.mobachess.render.OnlineAbilityRenderer
import org.mobachess.screen.ScreenNavigation
import org.mobachess.screen.SettingsScreen
import org.mobachess.session.GameSession
import org.mobachess.session.LocalGameSession
import org.mobachess.settings.ClientSettings
import java.lang.reflect.Proxy

/** Опциональный скрытый GL-прогон настоящих рендереров: mobachess.badgeUiSmoke=true. */
class PieceTypeBadgeUiSmoke {
    @Test fun badgesAndSettingsRenderAndToggleInLocalAndOnlineFixtures() {
        assumeTrue(System.getProperty("mobachess.badgeUiSmoke") == "true")
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            override fun create() { assets = GameAssets() }
            override fun render() {
                try { checkFlow() } catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            private fun checkFlow() {
                val data = mutableMapOf<String, Any>()
                val storage = Proxy.newProxyInstance(Preferences::class.java.classLoader, arrayOf(Preferences::class.java)) { proxy, method, args ->
                    when (method.name) {
                        "getFloat", "getBoolean" -> data[args[0] as String] ?: args[1]
                        "putBoolean" -> { data[args[0] as String] = args[1] as Boolean; proxy }
                        "flush" -> null
                        else -> error(method.name)
                    }
                } as Preferences
                val settings = ClientSettings(storage)
                val navigation = object : ScreenNavigation {
                    override fun menu() {}
                    override fun heroes() {}
                    override fun localMatch() {}
                    override fun sandbox() {}
                    override fun match(session: GameSession) {}
                }
                val ui = SettingsScreen(assets, navigation, settings)
                ui.resize(1600, 900); ui.render(0f)
                capture("piece-types-settings").dispose()
                val toggle = requireNotNull(ui.stage.root.findActor<TextButton>("setting-show-piece-type"))
                toggle.fire(ChangeListener.ChangeEvent())
                assertFalse(settings.showPieceType)
                assertEquals("Выключено", toggle.text.toString())
                assertFalse(ClientSettings(storage).showPieceType)
                toggle.fire(ChangeListener.ChangeEvent())
                assertTrue(settings.showPieceType)
                ui.dispose()
                val geometry = BoardGeometry()
                val batch = SpriteBatch()
                val projection = Matrix4().setToOrtho2D(0f, 0f, 1600f, 900f)
                val local = MatchRenderer(assets, geometry, settings)
                val controller = MatchController(LocalGameSession.preview())
                local.draw(batch, projection, controller, PieceDragState(), CastFlashTimeline())
                val localOn = capture("piece-types-local-on")
                settings.showPieceType = false
                local.draw(batch, projection, controller, PieceDragState(), CastFlashTimeline())
                val localOff = capture("piece-types-local-off")
                assertDifferent(localOn, localOff)
                localOn.dispose(); localOff.dispose(); local.dispose()
                val online = OnlineAbilityRenderer(assets, settings)
                val state = ClientGameState.decode("badges", 1, JsonReader().parse("""
                    {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":false,
                    "pieces":[
                    {"id":1,"side":"WHITE","body":"ROOK","hero_id":"PUDGE","position":{"row":1,"column":1},"stunned":true},
                    {"id":2,"side":"BLACK","body":"KNIGHT","hero_id":"SUN_WUKONG","position":{"row":4,"column":3},"silenced":true},
                    {"id":3,"side":"WHITE","body":"BISHOP","hero_id":"CHRONOMLIN","position":{"row":2,"column":5}},
                    {"id":4,"side":"BLACK","body":"PAWN","hero_id":"STRIX","position":{"row":5,"column":6},"blind_turns":1},
                    {"id":5,"side":"WHITE","body":"EGG","hero_id":"PHOENIX","position":{"row":4,"column":5}}],
                    "clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}
                """))
                online.updateStatuses(state, 0f)
                online.updateStatuses(state, .5f)
                fun drawOnline() {
                    Gdx.gl.glClearColor(0f, 0f, 0f, 1f); Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
                    batch.projectionMatrix = projection; batch.begin()
                    batch.setColor(1f, 1f, 1f, 1f)
                    batch.draw(assets.texture(assets.backgroundPath), 0f, 0f, 1600f, 900f)
                    batch.draw(assets.texture(assets.boardPath), geometry.x, geometry.y, geometry.width, geometry.height)
                    state.pieces.sortedByDescending { geometry.display(model.Position(it.position.row, it.position.column)).row }.forEach { online.piece(batch, geometry, it) }
                    batch.end()
                }
                settings.showPieceType = true; drawOnline()
                val onlineOn = capture("piece-types-on")
                settings.showPieceType = false; drawOnline()
                val onlineOff = capture("piece-types-off")
                assertDifferent(onlineOn, onlineOff)
                onlineOn.dispose(); onlineOff.dispose()
                settings.showPieceType = true; geometry.flipped = true; drawOnline()
                capture("piece-types-flipped").dispose()
                online.dispose(); batch.dispose()
            }
            private fun capture(name: String): Pixmap = Pixmap.createFromFrameBuffer(0, 0, 1600, 900).also {
                PixmapIO.writePNG(Gdx.files.absolute("build/reports/" + name + ".png"), it, 6, true)
            }
            private fun assertDifferent(on: Pixmap, off: Pixmap) {
                var changed = 0
                for (y in 0 until on.height) for (x in 0 until on.width) if (on.getPixel(x, y) != off.getPixel(x, y)) changed++
                assertTrue("Toggle must change rendered badges", changed > 100)
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Piece type badges smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
    }
}
