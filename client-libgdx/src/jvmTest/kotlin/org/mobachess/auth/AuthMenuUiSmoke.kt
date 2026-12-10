package org.mobachess.auth

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.graphics.glutils.HdpiMode
import com.badlogic.gdx.graphics.glutils.HdpiUtils
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.account.AccountSession
import org.mobachess.transport.platform.PlatformAccountApi

/** Настоящие клики, маскирование, вкладки и восстановление без отправки данных в сеть. */
object AuthMenuUiSmoke {
    private class Navigation : ScreenNavigation {
        var destination = ""
        override fun menu() { destination = "menu" }
        override fun heroes() {}
        override fun localMatch() {}
        override fun sandbox() {}
        override fun match(session: GameSession) {}
        override fun serverAddress() { destination = "server" }
    }

    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            lateinit var assets: GameAssets
            override fun create() { assets = GameAssets() }
            override fun render() {
                try { verify() } catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            private fun verify() {
                val account = AccountSession(PlatformAccountApi("https://localhost:8443"))
                val nav = Navigation()
                val screen = AccountScreen(assets, nav, account)
                try {
                    screen.resize(1600, 900); screen.show(); screen.render(.1f)
                    val username = screen.stage.root.findActor<TextField>("account-username")
                    val password = screen.stage.root.findActor<TextField>("account-password")
                    username.text = "Player_one"
                    password.text = "preview-password"
                    assertTrue(password.isPasswordMode)
                    assertSame(username, screen.stage.keyboardFocus)
                    capture(screen, "login")
                    click(screen, "account-playtest")
                    assertEquals("Закрытый плейтест", screen.stage.root.findActor<Label>("account-heading").text.toString())
                    val playtestKey = screen.stage.root.findActor<TextField>("account-playtest-key")
                    assertTrue(playtestKey.isPasswordMode)
                    assertSame(playtestKey, screen.stage.keyboardFocus)
                    playtestKey.text = "invalid"
                    click(screen, "account-submit")
                    assertFalse(account.busy)
                    assertTrue(screen.stage.root.findActor<Label>("account-status").text.contains("целиком"))
                    playtestKey.text = "CG" + "A".repeat(32)
                    capture(screen, "playtest")
                    capture(screen, "playtest-compact", 1280, 720)
                    click(screen, "account-password-login")
                    assertEquals("", playtestKey.text)
                    click(screen, "account-tab-active")
                    assertTrue(screen.stage.root.findActor<TextButton>("account-tab-active").isChecked)
                    click(screen, "account-toggle")
                    assertEquals("Создать аккаунт", screen.stage.root.findActor<Label>("account-heading").text.toString())
                    assertEquals("Player_one", username.text)
                    assertEquals("", password.text)
                    password.text = "preview-password"
                    click(screen, "account-remember")
                    assertFalse(screen.stage.root.findActor<CheckBox>("account-remember").isChecked)
                    capture(screen, "register")
                    capture(screen, "register-compact", 1280, 720)
                    capture(screen, "register-tall", 1200, 900)
                    capture(screen, "register-wide", 1920, 900)
                    password.text = "short"
                    click(screen, "account-submit")
                    assertTrue(screen.stage.root.findActor<Label>("account-status").text.contains("12"))
                    assertFalse(account.busy)
                    capture(screen, "register-validation")
                    click(screen, "account-toggle")
                    click(screen, "account-forgot")
                    assertTrue(screen.stage.root.findActor<TextField>("account-recovery-key").isPasswordMode)
                    capture(screen, "recover")
                    screen.stage.keyboardFocus = null
                    Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE)
                    screen.render(.1f)
                    assertNotNull(screen.stage.root.findActor<Actor>("account-forgot"))
                    click(screen, "server-change"); assertEquals("server", nav.destination)
                    click(screen, "back"); assertEquals("menu", nav.destination)
                } finally { screen.dispose(); account.close() }
                val registrationAccount = AccountSession(PlatformAccountApi("https://localhost:8443"))
                val registration = AccountScreen(assets, nav, registrationAccount, initialRegistration = true, requiredSignIn = true)
                try {
                    registration.resize(1600, 900); registration.show(); registration.render(.1f)
                    assertEquals("Создать аккаунт", registration.stage.root.findActor<Label>("account-heading").text.toString())
                    assertEquals("Выйти из игры", registration.stage.root.findActor<TextButton>("back").text.toString())
                } finally { registration.dispose(); registrationAccount.close() }
                val playtestAccount = AccountSession(PlatformAccountApi("https://localhost:8443"))
                val playtest = AccountScreen(assets, nav, playtestAccount, requiredSignIn = true,
                    playtestMode = true, telegramBotUrl = "https://t.me/cursedgrid_test?start=wave-2")
                try {
                    playtest.resize(1600, 900); playtest.show(); playtest.render(.1f)
                    assertEquals("Закрытый плейтест", playtest.stage.root.findActor<Label>("account-heading").text.toString())
                    assertNotNull(playtest.stage.root.findActor<TextField>("account-playtest-key"))
                    assertNotNull(playtest.stage.root.findActor<TextButton>("account-open-bot"))
                    assertNull(playtest.stage.root.findActor<Actor>("account-remember"))
                    assertNull(playtest.stage.root.findActor<Actor>("account-password-login"))
                    capture(playtest, "playtest-mode")
                    capture(playtest, "playtest-mode-compact", 1280, 720)
                } finally { playtest.dispose(); playtestAccount.close() }
            }

            private fun click(screen: AccountScreen, id: String) {
                val actor = screen.stage.root.findActor<Actor>(id) ?: error("Missing $id")
                val p = screen.viewport.project(actor.localToStageCoordinates(Vector2(actor.width / 2, actor.height / 2)))
                Gdx.input.inputProcessor.touchDown(p.x.toInt(), 899 - p.y.toInt(), 0, Input.Buttons.LEFT)
                Gdx.input.inputProcessor.touchUp(p.x.toInt(), 899 - p.y.toInt(), 0, Input.Buttons.LEFT)
                screen.render(.1f)
            }

            private fun capture(screen: AccountScreen, name: String, width: Int = 1600, height: Int = 900) {
                val buffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
                try {
                    HdpiUtils.setMode(HdpiMode.Pixels)
                    buffer.begin(); screen.resize(width, height); screen.render(.05f)
                    for (id in listOf("account-username", "account-password", "account-playtest-key", "account-playtest", "account-submit", "back")) {
                        val actor = screen.stage.root.findActor<Actor>(id) ?: continue
                        val p = actor.localToStageCoordinates(Vector2())
                        assertTrue("$name: $id clipped below screen", p.y >= 24f)
                        assertTrue("$name: $id clipped above screen", p.y + actor.height <= 876f)
                    }
                    val image = Pixmap.createFromFrameBuffer(0, 0, width, height)
                    try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/auth-menu/$name.png"), image, 6, true) }
                    finally { image.dispose(); buffer.end() }
                } finally { buffer.dispose(); HdpiUtils.setMode(HdpiMode.Logical) }
                screen.resize(1600, 900)
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Cursed Grid auth smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("AUTH_MENU_UI_OK: login, registration, playtest, recovery, validation, masking, navigation and four aspect ratios")
    }
}
