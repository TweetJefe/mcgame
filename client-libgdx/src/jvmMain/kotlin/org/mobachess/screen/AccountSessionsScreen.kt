package org.mobachess.screen

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets
import org.mobachess.session.account.AccountSession
import org.mobachess.transport.platform.AccountDeviceSession
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class AccountSessionsScreen(
    assets: GameAssets,
    navigation: ScreenNavigation,
    private val account: AccountSession,
) : SimpleScreen(assets, navigation) {
    private val openedSession = account.identity?.sessionId
    private val zone = ZoneId.systemDefault()
    private val date = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT).withZone(zone)
    private var sessions = emptyList<AccountDeviceSession>()
    private var page = 0
    private var loading = false
    private var confirming = false
    private var revoking = false
    private var leaving = false
    private var disposed = false
    private var notice = ""

    init { load() }

    private fun load(successMessage: String = "") {
        if (loading || revoking || !stillOpen()) return
        loading = true
        notice = "Загружаем сессии…"
        showList()
        account.listSessions().whenComplete { result, failure ->
            Gdx.app.postRunnable {
                if (!stillOpen()) return@postRunnable
                loading = false
                if (failure == null) {
                    sessions = result.sortedByDescending { it.current }
                    notice = successMessage.ifEmpty { if (sessions.isEmpty()) "Активных сессий нет." else "" }
                } else {
                    notice = listOf(successMessage, account.error ?: "Не удалось загрузить список.").filter { it.isNotBlank() }.joinToString(" ")
                }
                showList()
            }
        }
    }

    private fun showList() {
        confirming = false
        root.clearChildren()
        val header = Table()
        header.add(label("Активные сессии").apply { color = gold; setUiFontScale(1.25f) }).left().expandX()
        header.add(button("В профиль", "back", ::back)).width(190f).height(48f)
        root.add(header).growX().row()
        root.add(label("Время на этом устройстве (${zone.id})", true).apply { color = muted })
            .left().padTop(6f).padBottom(18f).row()

        val pages = ((sessions.size - 1).coerceAtLeast(0) / PAGE_SIZE) + 1
        page = page.coerceIn(0, pages - 1)
        val rows = Table().top()
        sessions.subList(page * PAGE_SIZE, minOf((page + 1) * PAGE_SIZE, sessions.size)).forEach { session ->
            rows.add(card(session)).growX().padBottom(8f).row()
        }
        root.add(rows).grow().row()
        root.add(label(notice, true).apply { name = "sessions-status"; setWrap(true) })
            .growX().minHeight(38f).row()

        val controls = Table()
        if (pages > 1) {
            controls.add(button("Назад", "sessions-previous") { page--; showList() }.apply {
                isDisabled = loading || page == 0
            }).width(140f).height(46f)
            controls.add(label("${page + 1} / $pages", true)).pad(0f, 16f, 0f, 16f)
            controls.add(button("Далее", "sessions-next") { page++; showList() }.apply {
                isDisabled = loading || page == pages - 1
            }).width(140f).height(46f)
        }
        controls.add().expandX()
        controls.add(button("Обновить", "sessions-refresh") { load() }.apply { isDisabled = loading })
            .width(180f).height(46f).padRight(12f)
        controls.add(button("Выйти на всех устройствах", "sessions-revoke-all") { confirm(null) }.apply {
            isDisabled = loading
        }).width(320f).height(46f)
        root.add(controls).growX()
    }

    private fun card(session: AccountDeviceSession): Table {
        val panel = Table().apply {
            background = controlAppearance.panel()
            pad(14f, 20f, 14f, 20f)
        }
        val info = Table()
        info.add(deviceLabel(session).apply {
            name = "sessions-device-${session.sessionId}"
            setEllipsis(true)
        }).minWidth(0f).growX().left()
        if (session.current) {
            info.add(label("Текущая сессия", true).apply { name = "sessions-current"; color = gold }).padLeft(16f)
        }
        panel.add(info).growX().left()
        panel.add(button("Завершить", "sessions-revoke-${session.sessionId}") { confirm(session) }.apply {
            isDisabled = loading
        }).width(180f).height(46f).padLeft(30f).row()
        panel.add(label("Вход ${date.format(session.createdAt)}     •     Обновление ${date.format(session.lastUsedAt)}" +
            "     •     До ${date.format(session.expiresAt)}     •     Код ${session.sessionId.take(8)}", true).apply { color = muted })
            .colspan(2).left().padTop(6f)
        return panel
    }

    private fun deviceLabel(session: AccountDeviceSession): Label {
        val text = session.deviceName?.takeIf { it.isNotBlank() } ?: "Устройство не указано"
        return label(if (assets.font.data.markupEnabled) text.replace("[", "[[") else text)
    }

    private fun confirm(target: AccountDeviceSession?) {
        if (loading || revoking || !stillOpen()) return
        confirming = true
        root.clearChildren()
        val panel = Table().apply {
            background = controlAppearance.panel()
            pad(32f)
            defaults().width(700f).spaceBottom(12f)
        }
        val title = when {
            target == null -> "Выйти на всех устройствах?"
            target.current -> "Завершить текущую сессию?"
            else -> "Завершить выбранную сессию?"
        }
        panel.add(label(title).apply { color = gold }).left().row()
        if (target != null) {
            panel.add(deviceLabel(target).apply { setWrap(true) }).left().row()
            panel.add(label("Вход ${date.format(target.createdAt)}   •   Код ${target.sessionId.take(8)}", true)).left().row()
        }
        val consequence = when {
            target == null -> "Потребуется снова войти на всех устройствах, включая это."
            target.current -> "Для доступа к аккаунту в этом клиенте потребуется новый вход."
            else -> "Для доступа к аккаунту в выбранной сессии потребуется новый вход."
        }
        panel.add(label(consequence, true).apply { setWrap(true) }).padBottom(8f).left().row()
        panel.add(button(if (target == null) "Выйти везде" else "Завершить сессию", "sessions-confirm") {
            revoke(target)
        }.apply { style = skin.get("danger", TextButton.TextButtonStyle::class.java) }).height(48f).row()
        panel.add(button("Отмена", "sessions-cancel", ::back)).height(48f)
        root.add(panel)
    }

    private fun revoke(target: AccountDeviceSession?) {
        if (!confirming || revoking || !stillOpen()) return
        revoking = true
        root.clearChildren()
        root.add(label("Завершаем сессии…"))
        val request = if (target == null) account.logoutAll() else account.revokeSession(target.sessionId)
        request.whenComplete { _, failure ->
            Gdx.app.postRunnable {
                if (!stillOpen()) return@postRunnable
                revoking = false
                if (failure != null) {
                    notice = account.error ?: "Не удалось подтвердить выход. Обновите список."
                    showList()
                } else if (target == null || target.current) {
                    leave()
                } else {
                    sessions = sessions.filterNot { it.sessionId == target.sessionId }
                    load("Сессия завершена.")
                }
            }
        }
    }

    private fun stillOpen(): Boolean {
        if (disposed || leaving) return false
        if (account.identity?.sessionId == openedSession && openedSession != null) return true
        leave()
        return false
    }

    private fun leave() {
        if (leaving || disposed) return
        leaving = true
        if (account.identity?.sessionId != openedSession) navigation.pendingResult(null)
        navigation.account()
    }

    override fun back() {
        if (revoking || leaving) return
        if (confirming) showList() else leave()
    }

    override fun update(delta: Float) {
        if (!loading && !revoking && account.identity?.sessionId != openedSession) leave()
    }

    override fun dispose() {
        disposed = true
        super.dispose()
    }

    private companion object { const val PAGE_SIZE = 5 }
}
