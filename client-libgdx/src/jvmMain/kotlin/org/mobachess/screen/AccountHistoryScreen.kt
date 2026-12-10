package org.mobachess.screen

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.utils.Align
import org.mobachess.assets.setUiFontScale
import org.mobachess.screen.menu.MenuAppearance
import org.mobachess.screen.menu.MenuDecoration
import org.mobachess.assets.GameAssets
import org.mobachess.session.account.AccountSession
import org.mobachess.transport.platform.AccountMatch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Страницы ограничены 20 записями; повторная загрузка заменяет страницу, не удваивая историю. */
class AccountHistoryScreen(assets: GameAssets, navigation: ScreenNavigation, private val account: AccountSession,
    private val pendingMatchId: String? = null, private val fromProfile: Boolean = false) : SimpleScreen(assets, navigation) {
    private val appearance = MenuAppearance(assets)
    private val statsStatus = appearance.label("Статистика загружается…", true).apply { name = "history-stats-status"; setWrap(true) }
    private val statValues = List(5) { Label("—", Label.LabelStyle(appearance.fonts.display, MenuDecoration.IVORY)) }
    private val status = appearance.label("", true).apply { name = "history-status"; setWrap(true) }
    private val pendingStatus = appearance.label("", true).apply { name = "history-pending-status"; color = MenuDecoration.CORAL; setWrap(true) }
    private val rows = Table().top().left()
    private val page = appearance.label("", true).apply { name = "history-page" }
    private var offset = 0
    private var count = 0
    private var busy = false
    private var disposed = false
    private var generation = 0
    private var statsFailed = false
    private val poll = pendingMatchId?.let { PendingResultPoll(System.nanoTime()) }
    private val polling get() = poll?.active == true
    private val previous = control("Назад", "history-previous") { load((offset - PAGE_SIZE).coerceAtLeast(0)) }
    private val next = control("Далее", "history-next") { load(offset + PAGE_SIZE) }
    private val retry = control("Обновить", "history-retry") { load(offset); loadStats() }

    init {
        root.pad(38f, 64f, 40f, 64f)
        root.add(appearance.label("CURSED GRID")).left().padBottom(12f).row()
        val header = Table()
        header.add(Label("История и статистика", Label.LabelStyle(appearance.fonts.display, MenuDecoration.IVORY)))
            .minWidth(0f).growX().left()
        header.add(control("В профиль", "history-profile", navigation::account)).width(170f).height(44f).padRight(12f)
        header.add(control("В меню", "back", navigation::menu)).width(170f).height(44f)
        root.add(header).growX().padBottom(8f).row()
        root.add(appearance.label("Игрок: ${account.identity?.username.orEmpty()}").apply { setWrap(true) })
            .growX().left().padBottom(22f).row()
        val metrics = Table()
        listOf("Партий", "Побед", "Поражений", "Ничьих", "Доля побед").forEachIndexed { index, title ->
            val card = Table().apply {
                background = appearance.decoration.button(MenuDecoration.BURGUNDY, MenuDecoration.CORAL)
                pad(10f, 12f, 12f, 12f)
                add(appearance.label(title)).padBottom(8f).row()
                statValues[index].name = "history-stat-$index"
                statValues[index].setAlignment(Align.center)
                statValues[index].setUiFontScale(.85f)
                add(statValues[index]).minWidth(0f).growX()
            }
            metrics.add(card).width(280f).height(100f).padRight(if (index < 4) 18f else 0f)
        }
        root.add(metrics).growX().row()
        root.add(statsStatus).growX().minHeight(26f).row()
        root.add(pendingStatus).growX().minHeight(26f).row()
        root.add(appearance.label("Последние завершённые партии")).left().padBottom(12f).row()
        val list = Table().apply {
            background = appearance.decoration.panel()
            pad(12f, 16f, 12f, 16f)
        }
        val headings = Table().left().apply { background = appearance.line(); pad(0f, 12f, 0f, 12f) }
        listOf("Результат", "Режим", "Дата и время", "Завершение", "Сторона").forEachIndexed { index, title ->
            headings.add(appearance.label(title, true)).width(COLUMNS[index]).height(44f).left()
        }
        list.add(headings).growX().row()
        rows.pad(0f, 12f, 0f, 12f)
        val scroll = ScrollPane(rows, appearance.scrollStyle()).apply {
            name = "history-scroll"
            setFadeScrollBars(false)
            setScrollingDisabled(true, false)
        }
        list.add(scroll).grow().minHeight(0f)
        root.add(list).grow().minHeight(0f).row()
        root.add(status).minHeight(45f).growX().left().row()
        val paging = Table()
        paging.add(previous).width(180f).height(46f).padRight(12f)
        paging.add(page).expandX()
        paging.add(next).width(180f).height(46f).padRight(12f)
        paging.add(retry).width(180f).height(46f)
        root.add(paging).growX()
        loadStats()
        load(0)
    }

    private fun loadStats() {
        account.loadStats().whenComplete { result, failure -> Gdx.app.postRunnable {
            if (!disposed) {
                statsFailed = failure != null
                if (failure == null) {
                    listOf(result.matches.toString(), result.wins.toString(), result.losses.toString(), result.draws.toString(),
                        "%.1f%%".format(result.winRate * 100)).forEachIndexed { index, value -> statValues[index].setText(value) }
                    statsStatus.setText("")
                } else statsStatus.setText("Статистика недоступна. Нажмите «Обновить».")
            }
        } }
    }

    private fun load(target: Int) {
        if (busy) return
        busy = true
        val request = ++generation
        status.setText("Загрузка…")
        account.loadHistory(PAGE_SIZE, target).whenComplete { result, failure -> Gdx.app.postRunnable {
            if (!disposed && generation == request) {
                busy = false
                if (failure != null) status.setText(account.error ?: "История недоступна. Повторите загрузку.")
                else {
                    offset = target; count = result.size
                    rows.clearChildren()
                    if (result.isEmpty()) rows.add(appearance.label("На этой странице пока нет завершённых партий", true)).left().pad(24f)
                    result.forEach(::addMatch)
                    status.setText(if (statsFailed) "Статистика недоступна; история загружена" else "Загружено записей: ${result.size}")
                    if (pendingMatchId != null && result.any { it.matchId == pendingMatchId }) {
                        val wasPolling = polling
                        poll?.stop()
                        navigation.pendingResult(null)
                        pendingStatus.setText("Результат сохранён в истории")
                        if (wasPolling) loadStats()
                    }
                }
            }
        } }
    }

    private fun addMatch(match: AccountMatch) {
        val mine = match.players.firstOrNull { it.playerId == account.identity?.playerId }
        val outcome = when (mine?.outcome) { "WIN" -> "Победа"; "LOSS" -> "Поражение"; "DRAW" -> "Ничья"; else -> "Завершена" }
        val reason = when (match.reason) {
            "RESIGNATION" -> "Сдача"
            "CHECKMATE" -> "Мат"
            "STALEMATE" -> "Пат"
            "TIMEOUT" -> "Время истекло"
            "DRAW" -> "Ничья"
            "INSUFFICIENT_MATERIAL" -> "Недостаточно фигур"
            "REPETITION" -> "Повторение позиции"
            else -> "Партия завершена"
        }
        val side = when (mine?.side) { "WHITE" -> "Белые"; "BLACK" -> "Чёрные"; else -> "—" }
        val finished = runCatching {
            Instant.parse(match.finishedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
        }.getOrDefault("Дата не указана")
        listOf(outcome, match.mode, finished, reason, side).forEachIndexed { index, text ->
            val tone = if (index == 0 && mine?.outcome == "LOSS") MenuDecoration.CORAL else MenuDecoration.IVORY
            val cell = Label(text, Label.LabelStyle(appearance.fonts.body, tone)).apply {
                name = "history-match-${match.matchId}-$index"
                setWrap(true)
                setAlignment(Align.left)
            }
            rows.add(cell).width(COLUMNS[index]).left().minHeight(68f)
        }
        rows.row()
        rows.add(com.badlogic.gdx.scenes.scene2d.ui.Image(appearance.line()))
            .colspan(5).width(COLUMNS.sum()).height(1.3f).row()
    }


    override fun update(delta: Float) {
        if (polling) {
            if (poll?.shouldRequest(System.nanoTime(), busy, account.identity != null) == true) load(0)
            if (!polling) {
                pendingStatus.setText(if (account.identity == null) "Выполните вход в аккаунт" else "Результат ещё не появился. Нажмите «Обновить».")
            } else {
                pendingStatus.setText("Ожидаем сохранения результата • проверка ${poll?.attempts ?: 0}/${PendingResultPoll.MAX_ATTEMPTS}")
            }
        }
        previous.isDisabled = busy || polling || offset == 0
        next.isDisabled = busy || polling || count < PAGE_SIZE
        retry.isDisabled = busy
        page.setText("Страница ${offset / PAGE_SIZE + 1} • по $PAGE_SIZE записей")
    }
    private fun control(text: String, id: String, work: () -> Unit) = TextButton(text, appearance.secondaryStyle()).apply {
        name = id
        setProgrammaticChangeEvents(false)
        addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) { if (!isDisabled) work() }
        })
    }

    override fun back() { if (fromProfile) navigation.account() else navigation.menu() }
    override fun drawBackground() { appearance.drawBackground(batch, wide = true) }
    override fun dispose() { disposed = true; generation++; poll?.stop(); super.dispose(); appearance.close() }
    companion object {
        const val PAGE_SIZE = 20
        private val COLUMNS = listOf(230f, 180f, 300f, 390f, 240f)
    }
}
