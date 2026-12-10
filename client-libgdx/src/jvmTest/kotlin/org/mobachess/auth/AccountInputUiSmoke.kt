package org.mobachess.auth

import com.badlogic.gdx.Application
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
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener.ChangeEvent
import com.badlogic.gdx.utils.Clipboard
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.scenes.scene2d.utils.UIUtils
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.account.AccountSession
import org.mobachess.transport.platform.PlatformAccountApi
import org.mobachess.transport.platform.PlatformHttpTransport
import org.mobachess.transport.platform.PlatformResponse
import java.lang.reflect.Proxy
import java.net.URI
import java.time.Instant
import java.util.concurrent.CompletableFuture

/** Настоящие Scene2D-события и GL-отрисовка четырёх форм; сеть заменена записью запросов. */
object AccountInputUiSmoke {
    private class Wire : PlatformHttpTransport {
        data class Call(val uri: URI, val body: String?, val result: CompletableFuture<PlatformResponse>)
        val calls = mutableListOf<Call>()
        override fun request(method: String, uri: URI, bearer: String?, body: String?) =
            CompletableFuture<PlatformResponse>().also { calls.add(Call(uri, body, it)) }
    }

    private val navigation = object : ScreenNavigation {
        override fun menu() {}
        override fun heroes() {}
        override fun localMatch() {}
        override fun sandbox() {}
        override fun match(session: GameSession) {}
    }
    private val pressed = mutableSetOf<Int>()
    private val now = Instant.parse("2026-12-10T12:00:00Z")
    private val sample = "  Abc123 !\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~  "

    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            override fun create() {
                val originalInput = Gdx.input
                val originalApp = Gdx.app
                val clipboard = object : Clipboard {
                    private var value = ""
                    override fun hasContents() = value.isNotEmpty()
                    override fun getContents() = value
                    override fun setContents(content: String) { value = content }
                }
                var assets: GameAssets? = null
                try {
                    Gdx.app = Proxy.newProxyInstance(Application::class.java.classLoader, arrayOf(Application::class.java)) { _, method, values ->
                        if (method.name == "getClipboard") clipboard
                        else method.invoke(originalApp, *(values ?: emptyArray()))
                    } as Application
                    Gdx.input = Proxy.newProxyInstance(Input::class.java.classLoader, arrayOf(Input::class.java)) { _, method, values ->
                        if (method.name == "isKeyPressed") pressed.contains(values!![0] as Int)
                        else method.invoke(originalInput, *(values ?: emptyArray()))
                    } as Input
                    assets = GameAssets()
                    for (mode in listOf("login", "register", "recover", "rotate")) verifyForm(assets, mode)
                } catch (error: Throwable) { failure = error }
                finally {
                    pressed.clear()
                    Gdx.input = originalInput
                    Gdx.app = originalApp
                    assets?.dispose()
                    Gdx.app.exit()
                }
            }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Account ASCII input smoke")
            setWindowedMode(1600, 900)
            setInitialVisible(false)
            setPauseWhenLostFocus(false)
            setPauseWhenMinimized(false)
            disableAudio(true)
        })
        failure?.let { throw it }
        println("ACCOUNT_INPUT_UI_OK: typed ASCII, atomic paste, four forms, validation and exact password requests")
    }

    private fun verifyForm(assets: GameAssets, mode: String) {
        val wire = Wire()
        val account = AccountSession(PlatformAccountApi("http://127.0.0.1:8000", wire) { now }, { it() }) { now }
        if (mode == "rotate") {
            val login = account.login("Player", sample, remember = false)
            wire.calls.single().result.complete(PlatformResponse(200, """
                {"access_token":"access","refresh_token":"refresh","expires_in":900,
                 "refresh_expires_at":"2027-01-01T12:00:00Z","session_id":"session","player_id":"player","username":"player"}
            """))
            login.join()
            wire.calls.clear()
        }
        val screen = AccountScreen(assets, navigation, account, initialRegistration = mode == "register")
        try {
            screen.resize(1600, 900)
            screen.show()
            if (mode == "recover") click(screen, "account-forgot")
            if (mode == "rotate") click(screen, "account-rotate")
            screen.render(0f)
            val password = field(screen, "account-password")
            assertTrue(password.isPasswordMode)
            assertEquals(128, password.maxLength)
            assertTrue(password.messageText.contains("EN"))
            if (mode != "rotate") verifyUsername(screen)
            verifyPassword(screen, password)
            capture(screen, "$mode-rejected-paste", 1280, 720)
            if (mode == "recover") {
                val key = field(screen, "account-recovery-key")
                assertTrue(key.isPasswordMode)
                key.text = "A".repeat(43)
            }
            password.text = "short"
            click(screen, "account-submit")
            screen.render(0f)
            assertTrue(wire.calls.isEmpty())
            assertTrue(status(screen).contains("12"))
            password.text = "X".repeat(128)
            assertEquals(128, password.text.length)
            password.text = sample
            screen.stage.keyboardFocus = password
            password.cursorPosition = password.text.length
            screen.stage.keyTyped('X')
            screen.stage.keyTyped('\b')
            assertEquals("", statusAfterRender(screen))
            capture(screen, mode, 1600, 900)
            capture(screen, "$mode-compact", 1280, 720)
            screen.stage.keyboardFocus = password
            screen.stage.keyTyped('\r')
            assertEquals(1, wire.calls.size)
            val request = wire.calls.single()
            val body = JsonReader().parse(request.body)
            val property = when (mode) { "recover" -> "new_password"; "rotate" -> "current_password"; else -> "password" }
            assertEquals(sample, body.getString(property))
            assertEquals(when (mode) {
                "recover" -> "/v1/auth/recover"
                "rotate" -> "/v1/auth/recovery-key"
                else -> "/v1/auth/$mode"
            }, request.uri.path)
            assertEquals("", password.text)
        } finally { screen.dispose(); account.close() }
    }

    private fun verifyUsername(screen: AccountScreen) {
        val username = field(screen, "account-username")
        screen.stage.keyboardFocus = username
        for (character in "Abc_019") screen.stage.keyTyped(character)
        assertEquals("Abc_019", username.text)
        for (character in "Русскийé中 .-@") screen.stage.keyTyped(character)
        assertEquals("Abc_019", username.text)
        username.selectAll()
        paste(screen, "PlayerЖ")
        assertEquals("Abc_019", username.text)
        assertEquals("Abc_019", username.selection)
        assertTrue(statusAfterRender(screen).contains("целиком"))
        paste(screen, "P".repeat(33), shiftInsert = true)
        assertEquals("Abc_019", username.text)
        paste(screen, "P".repeat(32))
        assertEquals("P".repeat(32), username.text)
        username.text = "ab"
        passwordForValidation(screen)
        click(screen, "account-submit")
        assertTrue(statusAfterRender(screen).contains("3-32"))
        username.text = "Player"
    }

    private fun passwordForValidation(screen: AccountScreen) { field(screen, "account-password").text = sample }

    private fun verifyPassword(screen: AccountScreen, password: TextField) {
        password.text = ""
        screen.stage.keyboardFocus = password
        val ascii = (' '..'~').joinToString("")
        for (character in ascii) screen.stage.keyTyped(character)
        assertEquals(ascii, password.text)
        for (character in "Кириллицаé中\ud83d\ude00\u00a0\u200b") screen.stage.keyTyped(character)
        assertEquals(ascii, password.text)
        assertTrue(statusAfterRender(screen).contains("EN"))
        password.text = sample
        password.setSelection(2, 8)
        val selection = password.selection
        val cursor = password.cursorPosition
        for (invalid in listOf("abcЖdef", "abcé", "abc中", "abc😀", "abc\u00a0", "abc\u200b", "abc\n", "abc\r", "abc\t", "abc\u0000", "abc\u007f", "X".repeat(129))) {
            paste(screen, invalid)
            assertEquals(sample, password.text)
            assertEquals(selection, password.selection)
            assertEquals(cursor, password.cursorPosition)
            assertTrue(statusAfterRender(screen).contains("целиком"))
        }
        password.selectAll()
        paste(screen, sample, shiftInsert = true)
        assertEquals(sample, password.text)
        password.setSelection(2, 8)
        paste(screen, "Replace")
        assertEquals(sample.replaceRange(2, 8, "Replace"), password.text)
        password.text = sample
        password.cursorPosition = password.text.length
        screen.stage.keyTyped('\b')
        assertEquals(sample.dropLast(1), password.text)
        password.text = sample
        password.text = "invalidЖpassword"
        assertEquals(sample, password.text)
        password.appendText("invalidЖ")
        assertEquals(sample, password.text)
    }

    private fun paste(screen: AccountScreen, value: String, shiftInsert: Boolean = false) {
        Gdx.app.clipboard.contents = value
        pressed.add(if (shiftInsert) Input.Keys.SHIFT_LEFT else if (UIUtils.isMac) Input.Keys.SYM else Input.Keys.CONTROL_LEFT)
        val key = if (shiftInsert) Input.Keys.INSERT else Input.Keys.V
        try { screen.stage.keyDown(key); screen.stage.keyUp(key) } finally { pressed.clear() }
    }

    private fun field(screen: AccountScreen, name: String): TextField = requireNotNull(screen.stage.root.findActor(name))
    private fun status(screen: AccountScreen) = screen.stage.root.findActor<Label>("account-status").text.toString()
    private fun statusAfterRender(screen: AccountScreen): String { screen.render(0f); return status(screen) }
    private fun click(screen: AccountScreen, name: String) { screen.stage.root.findActor<TextButton>(name).fire(ChangeEvent()) }

    private fun capture(screen: AccountScreen, name: String, width: Int, height: Int) {
        val buffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
        try {
            HdpiUtils.setMode(HdpiMode.Pixels)
            buffer.begin()
            screen.resize(width, height)
            screen.render(0f)
            val panel = (screen.stage.root.children.first() as Table).children.first()
            assertTrue("Form must fit vertically at $width x $height", panel.y >= 0f && panel.y + panel.height <= screen.viewport.worldHeight)
            val image = Pixmap.createFromFrameBuffer(0, 0, width, height)
            try { PixmapIO.writePNG(Gdx.files.local("build/reports/account-input/$name.png"), image, 6, true) }
            finally { image.dispose(); buffer.end() }
        } finally { buffer.dispose(); HdpiUtils.setMode(HdpiMode.Logical); screen.resize(1600, 900) }
    }
}
