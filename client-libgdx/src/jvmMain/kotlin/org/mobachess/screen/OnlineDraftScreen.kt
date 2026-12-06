package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Dialog
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Scaling
import game.heroes.HeroType
import model.FigureColor
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.ClientDraftState
import org.mobachess.match.state.OnlineDraftActionKind
import org.mobachess.match.state.OnlineDraftPhase
import org.mobachess.match.state.OnlineSide
import org.mobachess.match.state.OnlineSquare
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.session.online.OnlineMatchPhase
import org.mobachess.transport.platform.MatchInvite
import java.time.Instant

/** Сервер задаёт каталог, 16 шагов и допустимые клетки. Экран владеет только выбором курсора. */
class OnlineDraftScreen(assets: GameAssets, navigation: ScreenNavigation, val session: OnlineGameSession,
                        connect: Boolean = true, private val invitation: MatchInvite? = null) : SimpleScreen(assets, navigation) {
    private val title = label("Поиск соперника…").apply { color = gold }
    private val clocks = label("", true)
    private val opponentLabel = label("", true).apply { name = "draft-opponent-name" }
    private val heroDetails = HeroDetailsDialog(assets, skin)
    private var heroDialog: Dialog? = null
    private fun showHeroDetails(id: String) {
        heroDialog?.remove()
        heroDialog = heroDetails.show(stage, id)
    }
    private val status = label("", true).apply { setWrap(true) }
    private val rosters = label("", true).apply { setWrap(true) }
    private val order = Table()
    private val content = Table().top()
    private val footer = Table()
    private val selection = OnlineDraftSelection()
    private var exitDialog: Dialog? = null
    private var signature = ""
    private var transferred = false
    private var pendingAge = 0f
    private var submittedStatus = ""
    private val artView = DraftArtView(assets, skin, { id ->
        if (!selection.pending && session.canDraftChoose(id)) { selection.select(id); signature = "" }
    }, {
        val state = session.draftState
        val hero = selection.heroId
        if (state != null && hero != null && !selection.pending && session.canDraftChoose(hero)) {
            val accepted = if (state.expected?.kind == OnlineDraftActionKind.BAN) session.banHero(hero) else session.pickHero(hero)
            if (accepted) submitted(state.version)
        }
    }, ::back, heroPrefix = "online-hero-", confirmName = "online-confirm",
        reconnect = { selection.rejected(); session.connect(); signature = "" }, backLabel = "Покинуть драфт", showHelp = ::showHeroDetails)
    private val boardStyle = Button.ButtonStyle().apply {
        up = background("FFFFFF"); over = background("E5D8B8"); down = background("C7A65A"); disabled = up
    }

    init {
        skin.add("default", com.badlogic.gdx.scenes.scene2d.ui.Window.WindowStyle(assets.font, gold, background("17212CF5")).apply { stageBackground = background("00000088") })
        root.pad(24f)
        val header = Table()
        header.add(button("Покинуть драфт", "back", ::back)).width(230f).height(44f)
        header.add(title).expandX()
        header.add(button("Переподключиться", "online-reconnect") { selection.rejected(); session.connect(); signature = "" }).width(250f).height(44f)
        root.add(header).growX().padBottom(8f).row()
        root.add(opponentLabel).left().padBottom(6f).row()
        root.add(clocks).left().padBottom(6f).row()
        root.add(order).growX().padBottom(6f).row()
        root.add(rosters).growX().height(68f).padBottom(4f).row()
        root.add(content).grow().row()
        root.add(status).growX().height(64f).row()
        root.add(footer).growX().height(48f)
        stage.addActor(artView)
        artView.isVisible = false
        if (connect) session.connect()
    }

    override fun update(delta: Float) {
        if (session.matchPhase == OnlineMatchPhase.CANCELLED) {
            heroDialog?.remove(); heroDialog = null
            exitDialog?.remove(); exitDialog = null
            artView.isVisible = false; root.isVisible = true
            if (signature != "cancelled") {
                signature = "cancelled"; selection.rejected(); root.clearChildren()
                root.add(label(session.status).apply { setWrap(true) }).width(1000f).padBottom(30f).row()
                root.add(button("В меню", "draft-cancelled-menu") { navigation.menu() }).width(250f).height(48f)
            }
            return
        }
        if (session.matchPhase == OnlineMatchPhase.MATCH) {
            if (!transferred) {
                heroDialog?.remove(); heroDialog = null
                transferred = true
                navigation.onlineMatch(session)
            }
            return
        }
        status.setText(when {
            session.draftResignPending -> "Отменяем драфт…"
            selection.pending -> "Сохраняем выбор…"
            session.status.startsWith("Драфт:") -> when (session.draftState?.phase) {
                OnlineDraftPhase.SELECTION -> "Выбор героев"
                OnlineDraftPhase.PREPARATION -> "Подготовка к матчу"
                else -> "Ожидаем начала матча"
            }
            else -> session.status
        })
        val state = session.draftState
        if (state == null) {
            title.setText(when {
                !session.connected -> "Подключение…"
                invitation != null -> "Матч с ${invitation.username}"
                else -> "Поиск соперника…"
            })
            if (session.connected && invitation != null) {
                status.setText(if (invitation.expiresAt.isAfter(Instant.now())) "Ждём входа друга в матч…"
                    else "Время входа истекло. Вернитесь к друзьям, чтобы пригласить снова.")
            }
            return
        }
        val opponentText = session.opponentName?.let { "Соперник: $it" } ?: "Соперник: —"
        opponentLabel.setText(opponentText)
        artView.players(opponentText)
        selectionNotice(state).takeIf { it.isNotBlank() }?.let(status::setText)
        val choosing = state.phase == OnlineDraftPhase.SELECTION
        root.isVisible = !choosing
        artView.isVisible = choosing
        val choiceClock = OnlineDraftClockPresentation.from(state.clocks, state.expected?.side)
        if (choosing) artView.clocks(
            if (session.draftPaused) "Драфт приостановлен" else if (choiceClock.waitingForAutomaticChoice) choiceClock.label else "${if (choiceClock.label == "Запас") "Запас • " else ""}${sideName(state.expected?.side)} • ${kindName(state.expected?.kind)} • ${state.step + 1}/16",
            choiceClock.seconds?.toString() ?: "—",
            "Запас белых: ${seconds(state.clocks.reserveMs[OnlineSide.WHITE] ?: 0)} с\nЗапас чёрных: ${seconds(state.clocks.reserveMs[OnlineSide.BLACK] ?: 0)} с")
        selection.accept(state)
        if (selection.pending) {
            pendingAge += delta
            if (!session.connected || session.draftError != null || (session.status != submittedStatus && session.status.startsWith("Отклонено")) || pendingAge > 8f) selection.rejected()
        }
        val own = sideName(state.viewerSide)
        title.setText(when (state.phase) {
            OnlineDraftPhase.SELECTION -> "${sideName(state.expected?.side)} • ${kindName(state.expected?.kind)} • ${state.step + 1}/${state.order.size} • Вы: $own"
            OnlineDraftPhase.PREPARATION -> "Расстановка героев • Вы: $own"
            OnlineDraftPhase.COMPLETE -> "Драфт завершён • ждём начала матча"
        })
        clocks.setText(if (state.phase == OnlineDraftPhase.PREPARATION)
            "Серверное время подготовки: ${seconds(state.clocks.preparationMs)} с"
        else "${choiceClock.label}${choiceClock.seconds?.let { ": $it с" } ?: ""}   •   Запас белых: ${seconds(state.clocks.reserveMs[OnlineSide.WHITE] ?: 0)} с   •   Запас чёрных: ${seconds(state.clocks.reserveMs[OnlineSide.BLACK] ?: 0)} с")
        rosters.setText(OnlineSide.entries.joinToString("\n") { side -> "${sideName(side)}: ${state.rosters[side].orEmpty().joinToString(", ") { heroName(state, it) }.ifBlank { "—" }}" } +
            "\nБаны: ${state.bans.joinToString(", ") { heroName(state, it) }.ifBlank { "—" }}")
        if (choosing) artView.notice(selectionNotice(state))
        val key = "${state.version}:${state.phase}:${selection.heroId}:${selection.pending}:${session.connected}:${session.draftResignPending}:${session.draftPaused}"
        if (signature == key) return
        signature = key
        order.clearChildren()
        state.order.forEachIndexed { index, step ->
            val action = state.actions.firstOrNull { it.index == index }
            order.add(label("${index + 1} ${if (step.side == OnlineSide.WHITE) "Б" else "Ч"} ${kindName(step.kind)}${if (action?.automatic == true) " • авто" else ""}", true).apply {
                setUiFontScale(.75f)
                color = when { index < state.step -> muted; index == state.step -> gold; else -> Color.valueOf("57636D") }
            }).expandX().pad(3f)
            if (index == 7) order.row()
        }
        content.clearChildren(); footer.clearChildren()
        when (state.phase) {
            OnlineDraftPhase.SELECTION -> selection(state)
            OnlineDraftPhase.PREPARATION -> preparation(state)
            OnlineDraftPhase.COMPLETE -> content.add(label("Составы подтверждены. Ожидаем начала матча…"))
        }
    }

    private fun selection(state: ClientDraftState) {
        val picked = state.rosters.values.flatten().toSet()
        val heroes = state.catalog.map { hero -> DraftArtHero(hero.id, hero.displayName, hero.role,
            !selection.pending && session.canDraftChoose(hero.id), hero.id in state.bans, hero.id in picked) }
        val mine = state.expected?.side == state.viewerSide
        artView.refresh(heroes, state.actions.map { DraftArtAction(it.index, it.heroId, it.kind == OnlineDraftActionKind.BAN) },
            selection.heroId, state.step, state.expected?.kind == OnlineDraftActionKind.BAN,
            session.connected && !session.draftPaused && mine && !selection.pending && !session.draftResignPending,
            selectionNotice(state))
    }

    private fun preparation(state: ClientDraftState) {
        val targets = selection.legalTargets(state).toSet()
        val board = Table()
        val rows = if (state.viewerSide == OnlineSide.WHITE) (7 downTo 0).toList() else (0..7).toList()
        val columns = if (state.viewerSide == OnlineSide.WHITE) (0..7).toList() else (7 downTo 0).toList()
        rows.forEach { row ->
            board.add(label("${row + 1}", true)).width(24f)
            columns.forEach { column ->
                val square = OnlineSquare(row, column)
                val assignment = state.assignments.firstOrNull { it.square == square }
                val sprite = assignment?.heroId?.let { id -> HeroType.entries.firstOrNull { it.name == id } }?.let(assets::heroSprite)
                    ?: regularSprite(row, column)
                val cell = Button(boardStyle).apply {
                    name = "online-cell-$row-$column"
                    isDisabled = !session.connected || session.draftPaused || session.draftResignPending || square !in targets
                    setProgrammaticChangeEvents(false)
                    color = when { square in targets -> Color(.5f, .9f, .55f, 1f); (row + column) % 2 == 0 -> Color(.46f, .52f, .57f, 1f); else -> Color(.85f, .82f, .72f, 1f) }
                }
                if (sprite != null) cell.add(Image(TextureRegionDrawable(sprite)).apply { setScaling(Scaling.fit) }).size(45f)
                cell.addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: Actor?) {
                        val hero = selection.heroId ?: return
                        if (!cell.isDisabled && session.placeHero(hero, square)) submitted(state.version)
                    }
                })
                board.add(cell).size(50f).pad(1f)
            }
            board.row()
        }
        board.add()
        columns.forEach { board.add(label(('a' + it).toString(), true)).height(22f) }
        content.add(board).top().padRight(55f)
        val panel = Table().top().left()
        panel.add(label("Ваш состав • ${sideName(state.viewerSide)}").apply { color = gold }).left().padBottom(15f).row()
        state.rosters[state.viewerSide].orEmpty().forEach { hero ->
            val square = state.assignments.firstOrNull { it.heroId == hero && it.side == state.viewerSide }?.square
            panel.add(button("${heroName(state, hero)} — ${square?.let { "${'a' + it.column}${it.row + 1}" } ?: "не расставлен"}", "online-placement-$hero") {
                selection.select(hero); signature = ""
            }.apply { isDisabled = selection.pending || session.draftPaused || session.draftResignPending || !session.connected; isChecked = selection.heroId == hero }).width(540f).height(46f).padBottom(7f).left().row()
        }
        panel.add(button("Убрать выбранного героя", "online-clear-placement") {
            selection.heroId?.let { if (session.clearHeroPlacement(it)) submitted(state.version) }
        }.apply { isDisabled = selection.pending || session.draftPaused || session.draftResignPending || !session.connected || state.assignments.none { it.heroId == selection.heroId && it.side == state.viewerSide } }).width(540f).height(44f).padTop(10f).row()
        panel.add(label("Выберите своего героя и подсвеченную клетку.\nОставшихся героев сервер расставит по окончании времени.", true).apply { setWrap(true); color = muted }).width(540f).left().padTop(15f)
        content.add(panel).top().left()
        footer.add(label("Выберите своего героя и доступную клетку", true)).expandX().left()
    }

    private fun selectionNotice(state: ClientDraftState): String = listOfNotNull(
        session.draftError,
        when {
            session.draftResignPending -> "Отменяем драфт…"
            selection.pending -> "Сохраняем выбор…"
            else -> null
        },
        presenceNotice(state).takeIf { it.isNotBlank() },
        if (!session.draftPaused && state.expected?.side != state.viewerSide) "Выбирает соперник" else null
    ).joinToString("\n")

    private fun presenceNotice(state: ClientDraftState): String {
        if (!session.draftPaused) return ""
        val opponent = OnlineSide.entries.first { it != state.viewerSide }
        val presence = session.draftPresence[opponent]
        val reason = when {
            !session.connected -> "восстанавливаем соединение"
            presence?.connected == false -> "соперник отключился" +
                (presence.reconnectRemainingMs?.let { " • ${seconds(it)} с" } ?: "")
            else -> "проверяем подключения"
        }
        return "Пауза: $reason.\nЧасы остановлены, выбор недоступен."
    }

    override fun back() {
        heroDialog?.takeIf { it.stage != null }?.let { it.hide(); heroDialog = null; return }
        if (session.matchPhase != OnlineMatchPhase.DRAFT) { navigation.menu(); return }
        if (session.draftResignPending || exitDialog != null) return
        val dialog = object : Dialog("Покинуть драфт", skin) {
            override fun hide() { super.hide(null) }
            override fun result(value: Any?) {
                exitDialog = null
                if (value != true) return
                if (session.matchPhase == OnlineMatchPhase.CANCELLED || !session.connected) navigation.menu()
                else { session.resign(); signature = "" }
            }
        }
        dialog.name = "draft-exit-confirmation"
        dialog.pad(24f); dialog.padTop(48f)
        dialog.buttonTable.defaults().pad(12f).minWidth(170f).minHeight(48f)
        val penalty = session.draftState?.resignCountsAsLoss == true
        val explanation = if (session.connected && penalty)
            "Вы уже покидали предыдущий драфт. При повторном выходе вам будет засчитано поражение, а сопернику — победа. Покинуть драфт?"
            else if (session.connected) "Отменить драфт без поражения? Следующий выход до завершения партии будет засчитан как поражение. Дождитесь подтверждения сервера."
            else "Связь потеряна. Выйти в меню? Если вы не вернётесь вовремя, сервер отменит драфт без поражения."
        dialog.contentTable.add(label(explanation).apply { setWrap(true) }).width(850f).pad(24f)
        dialog.button("Остаться", false); dialog.button(if (session.connected && penalty) "Выйти с поражением" else if (session.connected) "Отменить драфт" else "В меню", true)
        exitDialog = dialog
        dialog.show(stage, null)
        dialog.setPosition((stage.width - dialog.width) / 2, (stage.height - dialog.height) / 2)
    }

    /** Только иллюстрация стандартной начальной доски; законность клеток приходит в placementTargets. */
    private fun regularSprite(row: Int, column: Int) = when (row) {
        1, 6 -> assets.regularSprite("pawn", if (row == 1) FigureColor.WHITE else FigureColor.BLACK)
        0, 7 -> assets.regularSprite(listOf("rook", "knight", "bishop", "queen", "king", "bishop", "knight", "rook")[column], if (row == 0) FigureColor.WHITE else FigureColor.BLACK)
        else -> null
    }
    private fun submitted(version: Long) { selection.submitted(version); pendingAge = 0f; submittedStatus = session.status; signature = "" }
    private fun heroName(state: ClientDraftState, id: String) = state.catalog.firstOrNull { it.id == id }?.displayName ?: id
    private fun sideName(side: OnlineSide?) = when (side) { OnlineSide.WHITE -> "Белые"; OnlineSide.BLACK -> "Чёрные"; null -> "—" }
    private fun kindName(kind: OnlineDraftActionKind?) = if (kind == OnlineDraftActionKind.BAN) "БАН" else "ПИК"
    private fun seconds(ms: Long) = (ms.coerceAtLeast(0) + 999) / 1000
    override fun dispose() { artView.dispose(); if (!transferred) session.close(); super.dispose() }
}
