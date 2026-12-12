package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.Preferences
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.graphics.glutils.HdpiMode
import com.badlogic.gdx.graphics.glutils.HdpiUtils
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Slider
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.Window
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.assets.UiFonts
import org.mobachess.screen.ScreenNavigation
import org.mobachess.screen.SettingsPanel
import org.mobachess.screen.SettingsScreen
import org.mobachess.screen.menu.ControlAppearance
import org.mobachess.session.GameSession
import org.mobachess.settings.ClientSetting
import org.mobachess.settings.ClientSettings
import java.lang.reflect.Proxy
import kotlin.math.roundToInt

/** Настоящие ползунки/переключатель, сохранение, клавиатура и встраивание в существующий Stage. */
object SettingsUiSmoke {
    private class Navigation : ScreenNavigation {
        var menus = 0
        var servers = 0
        override fun menu() { menus++ }
        override fun serverAddress() { servers++ }
        override fun heroes() {}
        override fun localMatch() {}
        override fun sandbox() {}
        override fun match(session: GameSession) {}
    }

    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            private var screen: SettingsScreen? = null
            override fun create() { assets = GameAssets() }
            override fun render() {
                try { checkFlow() } catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            private fun checkFlow() {
                val data = mutableMapOf<String, Any>()
                var flushes = 0
                val preferences = Proxy.newProxyInstance(Preferences::class.java.classLoader, arrayOf(Preferences::class.java)) { proxy, method, args ->
                    when (method.name) {
                        "getFloat", "getBoolean" -> data[args[0] as String] ?: args[1]
                        "putFloat", "putBoolean" -> { data[args[0] as String] = args[1]; proxy }
                        "flush" -> { flushes++; null }
                        else -> error(method.name)
                    }
                } as Preferences
                val settings = ClientSettings(preferences)
                val nav = Navigation()
                open(SettingsScreen(assets, nav, settings, playtestMode = true))
                assertNull(screen!!.stage.root.findActor<Actor>("server-change"))
                assertNotNull(screen!!.stage.root.findActor<Actor>("back"))
                open(SettingsScreen(assets, nav, settings))
                val panel = actor<SettingsPanel>("client-settings-panel")
                assertEquals(900f, panel.width, .01f)
                assertTrue(panel.height in 400f..600f)
                println("SETTINGS_PANEL_SIZE ${panel.width} x ${panel.height}; prefHeight=${panel.prefHeight}")
                capture("settings-default")
                println("SETTINGS_BACKBUFFER logical=${Gdx.graphics.width}x${Gdx.graphics.height} physical=${Gdx.graphics.backBufferWidth}x${Gdx.graphics.backBufferHeight}")
                val backbuffer = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
                try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/settings-ui/settings-backbuffer.png"), backbuffer, 6, true) }
                finally { backbuffer.dispose() }
                capture("settings-retina-3200x1800", 3200, 1800)
                capture("settings-4k-3840x2160", 3840, 2160)

                key(Input.Keys.TAB)
                assertEquals("setting-master", screen!!.stage.keyboardFocus.name)
                key(Input.Keys.HOME)
                assertEquals(0f, settings[ClientSetting.MASTER], 0f)
                key(Input.Keys.END)
                assertEquals(1f, settings[ClientSetting.MASTER], 0f)
                key(Input.Keys.LEFT)
                assertEquals(.99f, settings[ClientSetting.MASTER], .0001f)
                capture("settings-keyboard-focus")
                key(Input.Keys.TAB)
                assertEquals("setting-effects", screen!!.stage.keyboardFocus.name)
                actor<Slider>("setting-effects").isDisabled = true
                screen!!.stage.keyboardFocus = actor("setting-master")
                key(Input.Keys.TAB)
                assertEquals("setting-music", screen!!.stage.keyboardFocus.name)
                actor<Slider>("setting-effects").isDisabled = false
                key(Input.Keys.TAB)
                assertEquals("setting-brightness", screen!!.stage.keyboardFocus.name)
                key(Input.Keys.HOME)
                assertEquals(.5f, settings[ClientSetting.BRIGHTNESS], 0f)
                key(Input.Keys.RIGHT)
                assertEquals(.51f, settings[ClientSetting.BRIGHTNESS], .0001f)
                key(Input.Keys.END)
                assertEquals(1.5f, settings[ClientSetting.BRIGHTNESS], 0f)
                assertEquals("150%", actor<Label>("setting-brightness-value").text.toString())

                drag(ClientSetting.MASTER, .33f)
                drag(ClientSetting.EFFECTS, .17f)
                drag(ClientSetting.MUSIC, .76f)
                drag(ClientSetting.BRIGHTNESS, .4f)
                val beforeToggleFlushes = flushes
                click(actor("setting-show-piece-type"))
                assertFalse(settings.showPieceType)
                assertFalse(actor<TextButton>("setting-show-piece-type").isChecked)
                assertEquals("Выключено", actor<TextButton>("setting-show-piece-type").text.toString())
                assertEquals(beforeToggleFlushes + 1, flushes)
                val restored = ClientSettings(preferences)
                assertFalse(restored.showPieceType)
                ClientSetting.entries.forEach { assertEquals(settings[it], restored[it], 0f) }
                assertEquals(.33f, settings[ClientSetting.MASTER], .011f)
                assertEquals(.17f, settings[ClientSetting.EFFECTS], .011f)
                assertEquals(.76f, settings[ClientSetting.MUSIC], .011f)
                assertEquals(.9f, settings[ClientSetting.BRIGHTNESS], .011f)
                capture("settings-adjusted")
                capture("settings-narrow", 1280, 1024)
                capture("settings-wide", 1920, 900)
                capture("settings-compact", 1280, 720)

                key(Input.Keys.TAB)
                assertEquals("setting-show-piece-type", screen!!.stage.keyboardFocus.name)
                key(Input.Keys.SPACE)
                assertTrue(settings.showPieceType)
                key(Input.Keys.ENTER)
                assertFalse(settings.showPieceType)
                key(Input.Keys.TAB)
                assertEquals("back", screen!!.stage.keyboardFocus.name)
                key(Input.Keys.ENTER)
                assertEquals(1, nav.menus)
                key(Input.Keys.ESCAPE)
                assertEquals(2, nav.menus)
                click(actor("server-change"))
                assertEquals(1, nav.servers)

                val appearance = ControlAppearance(assets)
                val modal = Window("Настройки", appearance.windowStyle(assets.font)).apply {
                    isModal = true
                    isMovable = false
                    pad(36f, 20f, 20f, 20f)
                    add(SettingsPanel(assets, settings)).width(900f)
                    pack()
                    setPosition((1600f - width) / 2f, (900f - height) / 2f)
                }
                val previousStage = screen!!.stage
                previousStage.addActor(modal)
                screen!!.render(.05f)
                val embedded = modal.findActor<SettingsPanel>("client-settings-panel")!!
                assertSame(previousStage, embedded.stage)
                assertFalse(embedded.findActor<TextButton>("setting-show-piece-type").isChecked)
                previousStage.keyboardFocus = embedded.findActor("setting-master")
                key(Input.Keys.TAB)
                assertSame(embedded.findActor<Slider>("setting-effects"), previousStage.keyboardFocus)
                click(embedded.findActor("setting-show-piece-type"))
                assertTrue(settings.showPieceType)
                assertTrue(ClientSettings(preferences).showPieceType)
                capture("settings-modal")
                modal.remove()
                open(SettingsScreen(assets, nav, ClientSettings(preferences)))
                assertTrue(actor<TextButton>("setting-show-piece-type").isChecked)
                assertEquals(UiFonts.BASE_SCALE, assets.font.data.scaleX, 0f)
                ClientSetting.entries.forEach {
                    assertEquals(restored[it], actor<Slider>("setting-${it.key}").value, 0f)
                }
                println("SETTINGS_UI_OK: pointer sliders, percentages, Tab/arrows/Home/End, toggle, persistence/reopen, Escape/back/server, modal and 4 aspect ratios")
            }
            private fun open(next: SettingsScreen) {
                screen?.hide(); screen?.dispose()
                screen = next
                next.resize(1600, 900); next.show(); next.render(.05f)
            }
            private inline fun <reified T : Actor> actor(name: String): T = screen!!.stage.root.findActor(name) ?: error("Missing $name")
            private fun key(code: Int) {
                Gdx.input.inputProcessor.keyDown(code)
                Gdx.input.inputProcessor.keyUp(code)
                screen!!.render(.05f)
            }
            private fun point(actor: Actor, x: Float = actor.width / 2f): Vector2 =
                actor.localToStageCoordinates(Vector2(x, actor.height / 2f)).also { screen!!.stage.stageToScreenCoordinates(it) }
            private fun click(actor: Actor) {
                val p = point(actor)
                Gdx.input.inputProcessor.touchDown(p.x.roundToInt(), p.y.roundToInt(), 0, Input.Buttons.LEFT)
                Gdx.input.inputProcessor.touchUp(p.x.roundToInt(), p.y.roundToInt(), 0, Input.Buttons.LEFT)
                screen!!.render(.05f)
            }
            private fun drag(setting: ClientSetting, fraction: Float) {
                val slider = actor<Slider>("setting-${setting.key}")
                val from = point(slider)
                val to = point(slider, 12f + (slider.width - 24f) * fraction)
                Gdx.input.inputProcessor.touchDown(from.x.roundToInt(), from.y.roundToInt(), 0, Input.Buttons.LEFT)
                Gdx.input.inputProcessor.touchDragged(to.x.roundToInt(), to.y.roundToInt(), 0)
                Gdx.input.inputProcessor.touchUp(to.x.roundToInt(), to.y.roundToInt(), 0, Input.Buttons.LEFT)
                screen!!.render(.05f)
                assertSame(slider, screen!!.stage.keyboardFocus)
                assertEquals("${(slider.value * 100).roundToInt()}%", actor<Label>("setting-${setting.key}-value").text.toString())
            }
            private fun capture(name: String, width: Int = 1600, height: Int = 900) {
                val buffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
                try {
                    HdpiUtils.setMode(HdpiMode.Pixels)
                    buffer.begin(); screen!!.resize(width, height); screen!!.render(.05f)
                    val image = Pixmap.createFromFrameBuffer(0, 0, width, height)
                    try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/settings-ui/$name.png"), image, 6, true) }
                    finally { image.dispose(); buffer.end() }
                } finally { buffer.dispose(); HdpiUtils.setMode(HdpiMode.Logical) }
                screen!!.resize(1600, 900)
            }
            override fun dispose() { screen?.dispose(); assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Cursed Grid settings smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
    }
}
