package org.mobachess.auth

import org.mobachess.assets.setUiFontScale
import org.mobachess.screen.SimpleScreen
import org.mobachess.screen.ScreenNavigation

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import org.mobachess.assets.GameAssets
import org.mobachess.screen.menu.MenuAppearance
import org.mobachess.screen.menu.MenuDecoration
import org.mobachess.session.account.AccountSession
import java.util.concurrent.CompletableFuture

class AccountScreen(
    assets: GameAssets,
    navigation: ScreenNavigation,
    private val account: AccountSession,
    private val playAfterLogin: Boolean = false,
    private val initialRegistration: Boolean = false,
    private val requiredSignIn: Boolean = false,
    private val playtestMode: Boolean = false,
    private val telegramBotUrl: String? = null,
) : SimpleScreen(assets, navigation) {
    private enum class Form { LOGIN, REGISTER, PLAYTEST, RECOVER, PROFILE, ROTATE, KEY }
    private var form = Form.LOGIN
    private var keySource = Form.REGISTER
    private val appearance = MenuAppearance(assets)
    private val panel = Table()
    private val status = appearance.label("", true).apply { name = "account-status"; setWrap(true) }
    private val displayedKey = appearance.label("").apply {
        name = "account-issued-key"
        setAlignment(Align.center)
        setWrap(true)
    }
    private lateinit var username: TextField
    private lateinit var password: TextField
    private lateinit var recoveryKey: TextField
    private lateinit var playtestKey: TextField
    private lateinit var remember: CheckBox
    private val buttons = mutableListOf<TextButton>()
    private var requestBusy = false
    private var disposed = false
    private var notice = ""
    private var profileBack: TextButton? = null
    private var warningBox: Table? = null

    init {
        skin.add("default", appearance.fieldStyle())
        skin.add("default", appearance.checkStyle())
        username = field("account-username", "Имя игрока · EN", AccountInputRules.USERNAME)
        password = field("account-password", "Пароль · EN", AccountInputRules.PASSWORD, masked = true)
        recoveryKey = field("account-recovery-key", "Ключ восстановления", AccountInputRules.RECOVERY_KEY, masked = true)
        playtestKey = field("account-playtest-key", "Ключ или код из Telegram", AccountInputRules.PLAYTEST, masked = true)
        playtestKey.setTextFieldListener { _, character -> if (character == '\n' || character == '\r') submit() }
        password.setTextFieldListener { _, character -> if (character == '\n' || character == '\r') submit() }
        remember = CheckBox("  Запомнить вход", skin).apply {
            name = "account-remember"
            isChecked = !playtestMode
            imageCell.size(22f)
        }
        root.top().left().pad(84f, 92f, 48f, 0f)
        root.add(panel).width(510f).top().left()
        val initial = when {
            account.pendingRecoveryKey != null -> Form.KEY
            account.identity != null -> Form.PROFILE
            playtestMode -> Form.PLAYTEST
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
        playtestKey.text = ""
        displayedKey.setText("")
        status.setText("")
        status.color = if (next == Form.PROFILE) MenuDecoration.IVORY else com.badlogic.gdx.graphics.Color.WHITE
        panel.clearChildren()
        buttons.clear()
        profileBack?.remove()
        profileBack = null
        warningBox = null
        val entry = next == Form.LOGIN || next == Form.REGISTER
        val width = if (entry) 510f else if (next == Form.PROFILE) 600f else 580f
        root.clearChildren()
        root.padTop(if (next == Form.PROFILE) 42f else 84f)
        if (next == Form.PROFILE) {
            val scroll = ScrollPane(panel, appearance.scrollStyle()).apply {
                name = "account-profile-scroll"
                setScrollingDisabled(true, false)
                setFadeScrollBars(false)
            }
            root.add(scroll).width(width + 12f).growY().top().left()
            panel.top().left()
        } else root.add(panel).width(width).top().left()
        panel.defaults().width(width).spaceBottom(0f)
        panel.add(Label("CURSED GRID", Label.LabelStyle(appearance.fonts.heading, MenuDecoration.IVORY)))
            .left().padBottom(24f).row()
        if (next == Form.PROFILE) {
            showProfile(width)
            return
        }
        val heading = when (next) {
            Form.LOGIN -> "Вход в аккаунт"
            Form.REGISTER -> "Создать аккаунт"
            Form.PLAYTEST -> "Закрытый плейтест"
            Form.RECOVER -> "Восстановление пароля"
            Form.PROFILE -> account.identity?.username ?: "Аккаунт"
            Form.ROTATE -> "Новый ключ восстановления"
            Form.KEY -> "Сохраните ключ восстановления"
        }
        panel.add(Label(heading, Label.LabelStyle(appearance.fonts.display, MenuDecoration.IVORY)).apply {
            name = "account-heading"
            setUiFontScale(if (entry) .85f else .65f)
            setWrap(true)
        }).left().padBottom(12f).row()
        divider()
        when (next) {
            Form.LOGIN, Form.REGISTER -> {
                tabs(next)
                input(username, "Имя игрока · EN", if (next == Form.REGISTER) "3–32 символа: A–Z, a–z, 0–9 и _" else null)
                password.messageText = if (next == Form.REGISTER) "Придумайте пароль · EN" else "Пароль · EN"
                input(password, "Пароль · EN", "От 12 до 128 символов · ASCII")
                val options = Table()
                options.add(remember).left().expandX()
                if (next == Form.LOGIN) options.add(control("Забыли пароль?", "account-forgot", link = true) {
                    showForm(Form.RECOVER)
                }).right().height(38f)
                panel.add(options).height(42f).padBottom(16f).row()
                action(if (next == Form.LOGIN) "Войти" else "Создать аккаунт", "account-submit", ::submit)
                action("Закрытый плейтест · вход по ключу", "account-playtest", { showForm(Form.PLAYTEST) }, true)
            }
            Form.PLAYTEST -> {
                note("Ваше место в раннем CursedGrid. Получите персональный ключ у Telegram-бота и введите его здесь — регистрация не нужна.")
                input(playtestKey, "Ключ или одноразовый код входа")
                if (!playtestMode) panel.add(remember).height(42f).padBottom(16f).row()
                action("Войти в плейтест", "account-submit", ::submit)
                note("Для повторного входа откройте свой пропуск у Telegram-бота и получите одноразовый код. Ник и место останутся прежними.")
                if (telegramBotUrl != null) action("Открыть приглашение в Telegram", "account-open-bot", {
                    if (!Gdx.net.openURI(telegramBotUrl)) notice = "Не удалось открыть Telegram. Откройте бота вручную."
                }, true)
                if (!playtestMode) action("Войти по логину и паролю", "account-password-login", { showForm(Form.LOGIN) }, true)
            }
            Form.RECOVER -> {
                note("Введите имя игрока, сохранённый ключ и новый пароль. После сброса потребуется снова войти на всех устройствах.")
                input(username, "Имя игрока · EN")
                input(recoveryKey, "Ключ восстановления")
                password.messageText = "Новый пароль · EN"
                input(password, "Новый пароль · EN", "От 12 до 128 символов · ASCII")
                action("Сбросить пароль", "account-submit", ::submit)
            }
            Form.PROFILE -> Unit // Профиль собирается отдельно выше.
            Form.ROTATE -> {
                note("Подтвердите пароль аккаунта. При выдаче нового ключа прежний сразу перестанет действовать.")
                password.messageText = "Текущий пароль · EN"
                input(password, "Текущий пароль · EN", "Английские буквы, цифры и символы ASCII")
                action("Выдать новый ключ", "account-submit", ::submit)
            }
            Form.KEY -> {
                note("По этому ключу можно сменить пароль аккаунта. Сохраните его в менеджере паролей или запишите и храните в надёжном месте.")
                displayedKey.setText(account.pendingRecoveryKey)
                panel.add(displayedKey).height(88f).padBottom(12f).row()
                action("Скопировать ключ", "account-copy-key", {
                    account.pendingRecoveryKey?.let { Gdx.app.clipboard.contents = it }
                    notice = "Ключ скопирован в буфер обмена."
                }, true)
                action("Я сохранил ключ", "account-ack-key", ::acknowledgeKey)
            }
        }
        panel.add(status).minHeight(48f).padTop(8f).row()
        if (next != Form.KEY) {
            divider()
            val footer = Table()
            if (!playtestMode) {
                footer.add(control("Изменить сервер", "server-change", true, navigation::serverAddress))
                    .left().expandX().height(36f)
            }
            footer.add(control(when (next) {
                Form.RECOVER -> "Вернуться ко входу"
                Form.ROTATE -> "Вернуться в профиль"
                else -> if (requiredSignIn && account.identity == null) "Выйти из игры" else "В меню"
            }, "back", true, ::back)).right().expandX().height(36f)
            panel.add(footer).row()
        }
        focusFirstField()
    }

    private fun showProfile(width: Float) {
        panel.add(Label("Аккаунт", Label.LabelStyle(appearance.fonts.display, MenuDecoration.IVORY)))
            .left().padBottom(12f).row()
        divider()
        panel.add(Label(account.identity?.username.orEmpty(), Label.LabelStyle(appearance.fonts.control, MenuDecoration.IVORY)).apply {
            name = "account-profile-name"
            setWrap(true)
        }).left().padBottom(22f).row()
        action("Играть онлайн", "account-play", navigation::play)
        divider()
        profileRow("История и статистика", "account-history", navigation::historyFromProfile)
        profileRow("Активные сессии", "account-sessions", navigation::sessions)
        profileRow("Друзья", "account-friends", navigation::friends)
        divider()
        if (account.identity?.authMethod == "playtest") {
            note("Участник закрытого плейтеста. Для входа на другом устройстве используйте /login <этап> у Telegram-бота. Профилю не нужен пароль.")
        } else {
            profileRow("Получить новый ключ восстановления", "account-rotate", { showForm(Form.ROTATE) })
        }
        profileRow("Выйти из аккаунта", "account-logout", navigation::logout, danger = true)
        status.width = width - 32f
        val warning = Table().apply {
            name = "account-storage-warning"
            isVisible = false
            background = appearance.decoration.panel()
            pad(16f)
            add(status).width(width - 32f).growX()
        }
        warningBox = warning
        panel.add(warning).height(0f).row()
        if (!playtestMode) {
            divider()
            panel.add(control("Изменить сервер", "server-change", true, navigation::serverAddress).apply {
                label.setAlignment(Align.left)
            }).left().height(38f).row()
        }
        profileBack = control("В меню", "back", true, ::back).apply {
            setBounds(1320f, 797f, 180f, 44f)
            this@AccountScreen.stage.addActor(this)
        }
    }

    private fun profileRow(text: String, id: String, run: () -> Unit, danger: Boolean = false) {
        val actor = control("›  $text", id, true, run).apply {
            style = appearance.navigationStyle(danger)
            label.setAlignment(Align.left)
            label.setWrap(true)
            pad(10f, 16f, 10f, 12f)
        }
        panel.add(actor).minHeight(52f).growX().row()
    }

    private fun tabs(selected: Form) {
        val tabs = Table()
        listOf(Form.LOGIN to "Вход", Form.REGISTER to "Регистрация").forEach { (target, text) ->
            val id = if (target == selected) "account-tab-active" else "account-toggle"
            val tab = control(text, id, true) { if (form != target) showForm(target) }
            tab.style = appearance.tabStyle()
            tab.isChecked = target == selected
            tab.addListener(object : ChangeListener() {
                override fun changed(event: ChangeEvent?, actor: Actor?) {
                    if (target == form) tab.isChecked = true
                }
            })
            tabs.add(tab).width(230f).height(48f).padRight(12f)
        }
        panel.add(tabs).left().padBottom(20f).row()
    }

    private fun input(field: TextField, caption: String, hint: String? = null) {
        panel.add(appearance.label(caption)).left().padBottom(7f).row()
        panel.add(field).height(52f).row()
        if (hint != null) panel.add(appearance.label(hint, true)).left().padTop(6f).row()
        panel.add().height(16f).row()
    }

    private fun divider() {
        panel.add(Image(appearance.divider())).height(10f).padBottom(10f).row()
    }

    private fun control(text: String, id: String, link: Boolean = false, run: () -> Unit): TextButton =
        TextButton(text, if (link) appearance.linkStyle() else appearance.primaryStyle()).apply {
            name = id
            setProgrammaticChangeEvents(false)
            addListener(object : ChangeListener() {
                override fun changed(event: ChangeEvent?, actor: Actor?) {
                    if (!isDisabled && !requestBusy && !account.busy) run()
                }
            })
            buttons.add(this)
        }

    private fun action(text: String, id: String, run: () -> Unit, link: Boolean = false) {
        panel.add(control(text, id, link, run)).height(if (link) 42f else 54f).padBottom(8f).row()
    }

    private fun note(text: String) {
        panel.add(appearance.label(text, true).apply { setWrap(true) }).padBottom(18f).row()
    }

    private fun focusFirstField() {
        stage.keyboardFocus = when (form) {
            Form.LOGIN, Form.RECOVER, Form.REGISTER -> username
            Form.ROTATE -> password
            Form.PLAYTEST -> playtestKey
            else -> null
        }
    }

    private fun submit() {
        if (requestBusy || account.busy) return
        val source = form
        if (source == Form.PLAYTEST) {
            val code = playtestKey.text.trim().uppercase(java.util.Locale.ROOT).replace("-", "").replace(" ", "")
            if (!Regex("(?:CG|CL)[A-Z2-7]{32}").matches(code)) {
                notice = "Вставьте ключ или код целиком из сообщения Telegram-бота."
                return
            }
            requestBusy = true
            notice = ""
            account.playtest(code, remember.isChecked).whenComplete { _, failure ->
                Gdx.app.postRunnable {
                    if (!disposed) {
                        requestBusy = false
                        if (failure != null) notice = account.error ?: "Не удалось войти. Повторите попытку."
                        else { playtestKey.text = ""; afterSignIn() }
                    }
                }
            }
            return
        }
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
                        source == Form.LOGIN -> navigation.menu()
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
            Form.PLAYTEST -> if (playtestMode) {
                if (requiredSignIn && account.identity == null) Gdx.app.exit() else navigation.menu()
            } else showForm(Form.LOGIN)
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
        playtestKey.isDisabled = busy
        remember.isDisabled = busy
        val message = if (busy) "Подождите…" else listOfNotNull(notice.takeIf { it.isNotBlank() }, account.state.storageWarning).joinToString("\n")
        if (status.text.toString() != message) {
            status.setText(message)
            warningBox?.let { box ->
                box.isVisible = message.isNotBlank()
                panel.getCell(box).height(if (box.isVisible) box.prefHeight else 0f).padTop(if (box.isVisible) 16f else 0f)
                panel.invalidateHierarchy()
            }
        }
    }

    override fun drawBackground() { appearance.drawBackground(batch) }

    override fun dispose() {
        disposed = true
        password.text = ""
        recoveryKey.text = ""
        playtestKey.text = ""
        displayedKey.setText("")
        super.dispose()
        appearance.close()
    }

    private companion object {
        val USERNAME = Regex("[A-Za-z0-9_]{3,32}")
        val RECOVERY_KEY = Regex("[A-Za-z0-9_-]{43}")
    }
}

