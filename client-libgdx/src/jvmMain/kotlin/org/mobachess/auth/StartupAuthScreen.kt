package org.mobachess.auth

import org.mobachess.ClientBrand
import com.badlogic.gdx.Gdx
import org.mobachess.assets.GameAssets
import org.mobachess.screen.ScreenNavigation
import org.mobachess.screen.SimpleScreen
import org.mobachess.session.account.AccountSession

internal class StartupAuthScreen(
    assets: GameAssets,
    navigation: ScreenNavigation,
    private val account: AccountSession,
    private val signIn: (AuthEntry) -> Unit,
) : SimpleScreen(assets, navigation) {
    private val flow = StartupAuthFlow(
        { account.restore().thenApply { it != null } },
        { action -> Gdx.app.postRunnable(action) },
    )
    private val status = label("Проверяем сохранённый вход…").apply { setWrap(true) }
    private val retry = button("Повторить", "auth-retry") { flow.start() }
    private val login = button("Войти в аккаунт", "auth-login") { signIn(AuthEntry.LOGIN) }
    private var started = false
    private var leaving = false

    init {
        root.add(label(ClientBrand.NAME)).padBottom(24f).row()
        root.add(status).width(600f).minHeight(90f).row()
        root.add(retry).width(360f).height(48f).padBottom(10f).row()
        root.add(login).width(360f).height(48f).padBottom(10f).row()
        root.add(button("Изменить сервер", "server-change", navigation::serverAddress)).width(360f).height(48f).padBottom(10f).row()
        root.add(button("Выйти из игры", "auth-exit") { Gdx.app.exit() }).width(360f).height(48f)
        retry.isVisible = false
        login.isVisible = false
    }

    override fun show() {
        super.show()
        if (!started) { started = true; flow.start() }
    }

    override fun update(delta: Float) {
        if (leaving) return
        retry.isVisible = flow.state == StartupAuthState.ERROR
        login.isVisible = retry.isVisible
        when (flow.state) {
            StartupAuthState.CHECKING -> status.setText("Проверяем сохранённый вход…")
            StartupAuthState.ERROR -> status.setText(account.error ?: "Не удалось подключиться. Проверьте соединение и повторите попытку.")
            StartupAuthState.READY -> { leaving = true; navigation.menu() }
            StartupAuthState.REGISTER -> { leaving = true; signIn(AuthEntry.REGISTER) }
            StartupAuthState.LOGIN -> { leaving = true; signIn(AuthEntry.LOGIN) }
        }
    }

    override fun back() { Gdx.app.exit() }
    override fun dispose() { flow.close(); super.dispose() }
}
