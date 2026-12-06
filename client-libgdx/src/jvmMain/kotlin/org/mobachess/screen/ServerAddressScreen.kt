package org.mobachess.screen

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets
import org.mobachess.settings.normalizeServerAddress

class ServerAddressScreen(
    assets: GameAssets,
    navigation: ScreenNavigation,
    initialAddress: String,
    private val connect: (String) -> Unit,
    private val offline: () -> Unit,
) : SimpleScreen(assets, navigation) {
    private val address: TextField
    private val status = label("", true).apply { setWrap(true) }
    private var submitted = false

    init {
        installTextFieldStyle()
        address = TextField(initialAddress, skin).apply {
            name = "server-address"
            messageText = "https://example.trycloudflare.com"
            maxLength = 512
            setOnlyFontChars(false)
            setTextFieldListener { _, character -> if (character == '\n' || character == '\r') submit() }
        }
        root.add(label("Адрес сервера").apply { color = gold; setUiFontScale(1.3f) }).padBottom(24f).row()
        root.add(label("Вставьте адрес, который прислал организатор. Он сохранится для следующего запуска.", true)
            .apply { setWrap(true) }).width(760f).padBottom(20f).row()
        root.add(address).width(760f).height(54f).padBottom(12f).row()
        root.add(status).width(760f).minHeight(55f).row()
        root.add(button("Подключиться", "server-connect", ::submit)).width(360f).height(50f).padBottom(12f).row()
        root.add(button("Играть локально", "server-offline", offline)).width(360f).height(50f).padBottom(12f).row()
        root.add(button("Выйти из игры", "server-exit") { Gdx.app.exit() }).width(360f).height(50f)
    }

    private fun submit() {
        if (submitted) return
        try {
            val selected = normalizeServerAddress(address.text)
            submitted = true
            connect(selected)
        } catch (failure: IllegalArgumentException) {
            submitted = false
            status.setText(failure.message ?: "Проверьте адрес сервера.")
        } catch (_: Exception) {
            submitted = false
            status.setText("Не удалось настроить подключение или сохранить адрес. Повторите попытку.")
        }
    }

    override fun show() { super.show(); stage.keyboardFocus = address }
    override fun back() { Gdx.app.exit() }
}
