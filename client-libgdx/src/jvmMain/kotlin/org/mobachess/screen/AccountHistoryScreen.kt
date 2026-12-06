package org.mobachess.screen

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Table
import org.mobachess.assets.GameAssets
import org.mobachess.session.account.AccountSession
import org.mobachess.transport.platform.AccountMatch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Страницы ограничены 20 записями; повторная загрузка заменяет страницу, не удваивая историю. */
class AccountHistoryScreen(assets: GameAssets, navigation: ScreenNavigation, private val account: AccountSession,
    private val pendingMatchId: String? = null) : SimpleScreen(assets, navigation) {
    private val stats = label("Статистика загружается…")
    private val status = label("", true)
    private val pendingStatus = label("", true).apply { color = gold }
    private val rows = Table().top().left()
    private val page = label("", true)
    private var offset = 0
    private var count = 0
    private var busy = false
    private var disposed = false
    private var generation = 0
    private var statsFailed = false
    private val poll = pendingMatchId?.let { PendingResultPoll(System.nanoTime()) }
    private val polling get() = poll?.active == true
    private val previous = button("Назад", "history-previous") { load((offset - PAGE_SIZE).coerceAtLeast(0)) }
    private val next = button("Далее", "history-next") { load(offset + PAGE_SIZE) }
    private val retry = button("Обновить", "history-retry") { load(offset); loadStats() }

    init {
        val header = Table()
        header.add(label("История • ${account.identity?.username.orEmpty()}").apply { color = gold }).expandX().left()
        header.add(button("В меню", "back", navigation::menu)).width(160f).height(44f)
        root.add(header).growX().padBottom(28f).row()
        root.add(stats).growX().padBottom(20f).row()
        root.add(pendingStatus).growX().height(28f).row()
        root.add(label("Последние завершённые партии", true).apply { color = muted }).left().padBottom(12f).row()
        root.add(ScrollPane(rows, ScrollPane.ScrollPaneStyle()).apply { setFadeScrollBars(false); setScrollingDisabled(true, false) }).grow().row()
        root.add(status).height(45f).left().row()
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
                stats.setText(if (failure == null) "Партий ${result.matches}   •   Побед ${result.wins}   •   Поражений ${result.losses}   •   Ничьих ${result.draws}   •   Победы ${"%.1f".format(result.winRate * 100)}%"
                    else "Статистика недоступна. Нажмите «Обновить».")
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
                    if (result.isEmpty()) rows.add(label("На этой странице пока нет завершённых партий", true)).left()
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
        val card = Table().apply { background = this@AccountHistoryScreen.background("202B35"); pad(16f) }
        card.add(label("$outcome • ${match.mode}").apply { color = gold }).left().row()
        card.add(label("$finished   •   $reason", true)).left().padTop(6f).row()
        card.add(label("Сторона: $side", true).apply { color = muted }).left()
        rows.add(card).width(1430f).padBottom(10f).row()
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
    override fun dispose() { disposed = true; generation++; poll?.stop(); super.dispose() }
    companion object { const val PAGE_SIZE = 20 }
}
