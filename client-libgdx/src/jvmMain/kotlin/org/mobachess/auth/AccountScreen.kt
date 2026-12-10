package org.mobachess.auth

import org.mobachess.assets.setUiFontScale
import org.mobachess.screen.SimpleScreen
import org.mobachess.screen.ScreenNavigation

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Scaling
import org.mobachess.assets.GameAssets
import org.mobachess.session.account.AccountSession
import java.util.concurrent.CompletableFuture

class AccountScreen(
    assets: GameAssets,
    navigation: ScreenNavigation,
    private val account: AccountSession,
    private val playAfterLogin: Boolean = false,
    private val initialRegistration: Boolean = false,
    private val requiredSignIn: Boolean = false,
) : SimpleScreen(assets, navigation) {
    private enum class Form { LOGIN, REGISTER, RECOVER, PROFILE, ROTATE, KEY }
    private var form = Form.LOGIN
    private var keySource = Form.REGISTER
    private val panel = Table()
    private val status = label("", true).apply { name = "account-status"; setWrap(true) }
    private val displayedKey = label("").apply {
        name = "account-issued-key"
        setAlignment(Align.center)
        setWrap(true)
    }
    private lateinit var username: TextField
    private lateinit var password: TextField
    private lateinit var recoveryKey: TextField
    private lateinit var remember: CheckBox
    private val buttons = mutableListOf<TextButton>()
    private var requestBusy = false
    private var disposed = false
    private var notice = ""

    init {
        installTextFieldStyle()
        skin.add("default", CheckBox.CheckBoxStyle().apply {
            font = assets.small
            fontColor = Color.valueOf("EEE9DF")
            checkboxOff = this@AccountScreen.background("586570")
            checkboxOn = this@AccountScreen.background("E5C88B")
        })
        username = field("account-username", "Имя игрока · EN", AccountInputRules.USERNAME)
        password = field("account-password", "Пароль · EN", AccountInputRules.PASSWORD, masked = true)
        recoveryKey = field("account-recovery-key", "Ключ восстановления", AccountInputRules.RECOVERY_KEY, masked = true)
        password.setTextFieldListener { _, character -> if (character == '\n' || character == '\r') submit() }
        remember = CheckBox("  Запомнить вход на этом устройстве", skin).apply {
            name = "account-remember"
            isChecked = true
            image.setScaling(Scaling.stretch)
            imageCell.size(20f)
        }
        panel.background = background("17212B")
        panel.pad(32f)
        root.add(panel)
        val initial = when {
            account.pendingRecoveryKey != null -> Form.KEY
            account.identity != null -> Form.PROFILE
            initialRegistration -> Form.REGISTER
            else -> Form.LOGIN
        }
        showForm(initial, account.error.orEmpty())
    }

    private fun field(id: String, hint: String, rules: AccountInputRules, masked: Boolean = false) =
        AccountTextField(skin, rules) { notice = it }.apply {
            name = id
            messageText = hint
            isPasswordMode = masked
            if (masked) setPasswordCharacter('•')
            addListener(object : ChangeListener() {
                override fun changed(event: ChangeEvent?, actor: Actor?) { notice = "" }
            })
        }

    private fun showForm(next: Form, message: String = "") {
        form = next
        notice = message
        stage.keyboardFocus = null
        password.text = ""
        recoveryKey.text = ""
        displayedKey.setText("")
        panel.clearChildren()
        buttons.clear()
        panel.defaults().width(570f).spaceBottom(8f)
        val heading = when (next) {
            Form.LOGIN -> "Вход в аккаунт"
            Form.REGISTER -> "Регистрация"
            Form.RECOVER -> "Восстановление пароля"
            Form.PROFILE -> account.identity?.username ?: "Аккаунт"
            Form.ROTATE -> "Новый ключ восстановления"
            Form.KEY -> "Сохраните ключ восстановления"
        }
        panel.add(label(heading).apply { color = gold; setUiFontScale(1.25f) }).padBottom(10f).row()
        if (next in listOf(Form.LOGIN, Form.REGISTER, Form.RECOVER, Form.ROTATE)) {
            note("Раскладка EN: имя — A-Z, a-z, 0-9 и _; пароль — английские буквы, цифры, пробелы и символы ASCII.")
        }
        when (next) {
            Form.LOGIN, Form.REGISTER -> {
                if (next == Form.REGISTER) note("Для имени подойдут 3-32 латинские буквы, цифры и знак _. Длина пароля — от 12 до 128 символов.")
                panel.add(username).height(48f).row()
                password.messageText = if (next == Form.REGISTER) "Придумайте пароль · EN" else "Пароль · EN"
                panel.add(password).height(48f).row()
                panel.add(remember).height(38f).left().row()
                action(if (next == Form.LOGIN) "Войти" else "Создать аккаунт", "account-submit", ::submit)
                if (next == Form.LOGIN) {
                    action("Забыл пароль", "account-forgot") { showForm(Form.RECOVER) }
                    action("Создать аккаунт", "account-toggle") { showForm(Form.REGISTER) }
                } else action("Уже есть аккаунт", "account-toggle") { showForm(Form.LOGIN) }
            }
            Form.RECOVER -> {
                note("Введите имя игрока, сохранённый ключ и новый пароль длиной от 12 до 128 символов. После сброса потребуется снова войти на всех устройствах.")
                panel.add(username).height(48f).row()
                panel.add(recoveryKey).height(48f).row()
                password.messageText = "Новый пароль · EN"
                panel.add(password).height(48f).row()
                action("Сбросить пароль", "account-submit", ::submit)
            }
            Form.PROFILE -> {
                action("Играть онлайн", "account-play", navigation::play)
                action("История и статистика", "account-history", navigation::history)
                action("Активные сессии", "account-sessions", navigation::sessions)
                action("Друзья", "account-friends", navigation::friends)
                action("Получить новый ключ восстановления", "account-rotate") { showForm(Form.ROTATE) }
                action("Выйти из аккаунта", "account-logout", navigation::logout)
            }
            Form.ROTATE -> {
                note("Подтвердите пароль аккаунта. При выдаче нового ключа прежний сразу перестанет действовать.")
                password.messageText = "Текущий пароль · EN"
                panel.add(password).height(48f).row()
                action("Выдать новый ключ", "account-submit", ::submit)
            }
            Form.KEY -> {
                note("По этому ключу можно сменить пароль аккаунта. Сохраните его в менеджере паролей или запишите и храните в надёжном месте.")
                displayedKey.setText(account.pendingRecoveryKey)
                panel.add(displayedKey).height(75f).row()
                action("Скопировать ключ", "account-copy-key") {
                    account.pendingRecoveryKey?.let { Gdx.app.clipboard.contents = it }
                    notice = "Ключ скопирован в буфер обмена."
                }
                action("Я сохранил ключ", "account-ack-key", ::acknowledgeKey)
            }
        }
        panel.add(status).minHeight(44f).row()
        if (next != Form.KEY) action("Изменить сервер", "server-change", navigation::serverAddress)
        if (next != Form.KEY) action(when (next) {
            Form.RECOVER -> "Вернуться ко входу"
            Form.ROTATE -> "Вернуться в профиль"
            else -> if (requiredSignIn && account.identity == null) "Выйти из игры" else "В меню"
        }, "back", ::back)
        focusFirstField()
    }

    private fun action(text: String, id: String, run: () -> Unit) {
        val actor = button(text, id) { if (!requestBusy && !account.busy) run() }
        buttons.add(actor)
        panel.add(actor).height(46f).row()
    }

    private fun note(text: String) {
        panel.add(label(text, true).apply { setWrap(true) }).padBottom(8f).row()
    }

    private fun focusFirstField() {
        stage.keyboardFocus = when (form) {
            Form.LOGIN, Form.RECOVER, Form.REGISTER -> username
            Form.ROTATE -> password
            else -> null
        }
    }

    private fun submit() {
        if (requestBusy || account.busy) return
        val source = form
        val name = username.text
        val secret = password.text
        if (source != Form.ROTATE && !USERNAME.matches(name)) {
            notice = "Введите имя игрока: 3-32 латинские буквы, цифры или знак _."
            return
        }
        if (!AccountInputRules.PASSWORD.accepts(secret)) {
            notice = AccountInputRules.PASSWORD.hint
            return
        }
        if (secret.length !in 12..128) {
            notice = if (secret.isEmpty()) "Введите пароль." else "Длина пароля — от 12 до 128 символов."
            return
        }
        val key = recoveryKey.text
        if (source == Form.RECOVER && !RECOVERY_KEY.matches(key)) {
            notice = "Введите все 43 символа ключа восстановления."
            return
        }
        val request: CompletableFuture<*> = when (source) {
            Form.LOGIN -> account.login(name, secret, remember.isChecked)
            Form.REGISTER -> account.register(name, secret, remember.isChecked)
            Form.RECOVER -> account.recover(name, key, secret)
            Form.ROTATE -> account.rotateRecoveryKey(secret)
            else -> return
        }
        requestBusy = true
        notice = ""
        password.text = ""
        recoveryKey.text = ""
        request.whenComplete { _, failure ->
            Gdx.app.postRunnable {
                if (!disposed) {
                    requestBusy = false
                    when {
                        failure != null -> {
                            val message = account.error ?: "Не удалось выполнить запрос. Проверьте данные и соединение."
                            if (source == Form.ROTATE && account.identity == null) showForm(Form.LOGIN, message) else notice = message
                        }
                        source == Form.LOGIN -> afterSignIn()
                        account.pendingRecoveryKey != null -> { keySource = source; showForm(Form.KEY) }
                        else -> showForm(if (account.identity != null) Form.PROFILE else Form.LOGIN,
                            "Платформа не вернула ключ. После входа получите новый ключ в профиле.")
                    }
                }
            }
        }
    }

    private fun acknowledgeKey() {
        account.acknowledgeRecoveryKey()
        displayedKey.setText("")
        when (keySource) {
            Form.RECOVER -> showForm(Form.LOGIN, "Пароль изменён. Войдите с новым паролем.")
            Form.ROTATE -> showForm(Form.PROFILE, "Новый ключ восстановления действует.")
            else -> afterSignIn()
        }
    }

    private fun afterSignIn() {
        if (account.state.storageWarning != null) showForm(Form.PROFILE)
        else if (playAfterLogin) navigation.play()
        else navigation.menu()
    }

    override fun show() {
        super.show()
        focusFirstField()
    }

    override fun back() {
        if (requestBusy || account.busy) return
        when (form) {
            Form.KEY -> return
            Form.RECOVER -> showForm(Form.LOGIN)
            Form.ROTATE -> showForm(Form.PROFILE)
            else -> if (requiredSignIn && account.identity == null) Gdx.app.exit() else navigation.menu()
        }
    }

    override fun update(delta: Float) {
        val busy = requestBusy || account.busy
        buttons.forEach { it.isDisabled = busy }
        username.isDisabled = busy
        password.isDisabled = busy
        recoveryKey.isDisabled = busy
        remember.isDisabled = busy
        status.setText(if (busy) "Подождите…" else listOfNotNull(notice.takeIf { it.isNotBlank() }, account.state.storageWarning).joinToString("\n"))
    }

    override fun dispose() {
        disposed = true
        password.text = ""
        recoveryKey.text = ""
        displayedKey.setText("")
        super.dispose()
    }

    private companion object {
        val USERNAME = Regex("[A-Za-z0-9_]{3,32}")
        val RECOVERY_KEY = Regex("[A-Za-z0-9_-]{43}")
    }
}

