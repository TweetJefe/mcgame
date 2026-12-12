package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.Dialog
import com.badlogic.gdx.scenes.scene2d.ui.Table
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
    private fun canPrepare(): Boolean = session.connected && !session.draftPaused && !session.draftResignPending &&
        !selection.pending && session.matchPhase == OnlineMatchPhase.DRAFT && session.draftState?.phase == OnlineDraftPhase.PREPARATION

    private val preparationView = PreparationBoardView(assets, skin,
        enabled = ::canPrepare,
        targets = { id ->
            val state = session.draftState
            if (state != null && canPrepare() && id in state.rosters[state.viewerSide].orEmpty())
                state.placementTargets[id].orEmpty().map { model.Position(it.row, it.column) }.toSet()
            else emptySet()
        },
        select = { id -> selection.select(id) },
        place = { id, square ->
            val state = session.draftState
            if (state != null && canPrepare() && session.placeHero(id, OnlineSquare(square.row, square.column))) {
                submitted(state.version); true
            } else false
        },
        clear = { id ->
            val state = session.draftState
            if (state != null && canPrepare() && session.clearHeroPlacement(id)) {
                submitted(state.version); true
            } else false
        },
        back = ::back, heroPrefix = "online-placement-", cellPrefix = "online-cell-",
        backLabel = "Покинуть драфт", reconnect = { selection.rejected(); session.connect(); signature = "" })


    init {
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
        stage.addActor(preparationView)
        artView.isVisible = false
        if (connect) session.connect()
    }

    override fun update(delta: Float) {
        if (session.matchPhase == OnlineMatchPhase.CANCELLED) {
            heroDialog?.remove(); heroDialog = null
            exitDialog?.remove(); exitDialog = null
            preparationView.cancelDrag(); preparationView.isVisible = false
            artView.isVisible = false; root.isVisible = true
            if (signature != "cancelled") {
                signature = "cancelled"; selection.rejected(); root.clearChildren()
                root.add(label(session.status).apply { setWrap(true) }).width(1000f).padBottom(30f).row()
                root.add(button("В меню", "draft-cancelled-menu") { navigation.menu() }).width(250f).height(48f)
            }
            return
        }
        if (session.matchPhase == OnlineMatchPhase.MATCH) {
            preparationView.cancelDrag()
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
        val preparing = state.phase == OnlineDraftPhase.PREPARATION
        root.isVisible = !choosing && !preparing
        artView.isVisible = choosing
        preparationView.isVisible = preparing
        if (preparing) {
            preparationView.clock(seconds(state.clocks.preparationMs))
            preparationView.notice(listOfNotNull(selectionNotice(state).takeIf { it.isNotBlank() },
                "Когда время закончится, оставшиеся герои займут места автоматически.").joinToString("\n\n"))
        } else preparationView.cancelDrag()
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
            "Время на подготовку: ${seconds(state.clocks.preparationMs)} с"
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
        val mine = state.expected?.side == state.viewerSide
        val legal = state.availableHeroes.takeIf { mine }
        val heroes = state.catalog.map { hero ->
            val owner = state.rosters.entries.firstOrNull { hero.id in it.value }?.key
            DraftArtHero(hero.id, hero.displayName, hero.role, legal?.contains(hero.id),
                hero.id in state.bans, owner?.figureColor())
        }
        artView.refresh(heroes, state.order.map { DraftArtStep(it.side == OnlineSide.WHITE, it.kind == OnlineDraftActionKind.BAN) },
            state.actions.map { DraftArtAction(it.index, it.heroId) },
            selection.heroId, state.step, state.expected?.kind == OnlineDraftActionKind.BAN,
            session.connected && !session.draftPaused && mine && !selection.pending && !session.draftResignPending,
            selectionNotice(state), viewerSide = state.viewerSide.figureColor())
    }

    private fun OnlineSide.figureColor() = if (this == OnlineSide.WHITE) FigureColor.WHITE else FigureColor.BLACK

    private fun preparation(state: ClientDraftState) {
        val side = state.viewerSide.figureColor()
        val own = state.rosters[state.viewerSide].orEmpty().toSet()
        preparationView.present(PreparationBoardState(side,
            state.catalog.filter { it.id in own }.map { PreparationHero(it.id, it.displayName, it.role) },
            state.assignments.map { PreparationAssignment(it.heroId,
                if (it.side == OnlineSide.WHITE) FigureColor.WHITE else FigureColor.BLACK,
                model.Position(it.square.row, it.square.column)) }, canPrepare()))
    }

    private fun selectionNotice(state: ClientDraftState): String = listOfNotNull(
        session.draftError,
        when {
            session.draftResignPending -> "Отменяем драфт…"
            selection.pending -> "Сохраняем выбор…"
            else -> null
        },
        presenceNotice(state).takeIf { it.isNotBlank() },
        if (state.phase == OnlineDraftPhase.SELECTION && !session.draftPaused && state.expected?.side != state.viewerSide) "Выбирает соперник" else null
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
        preparationView.cancelDrag()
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
            else if (session.connected) "Отменить драфт без поражения? Следующий выход до завершения партии будет засчитан как поражение. Дождитесь подтверждения."
            else "Связь потеряна. Выйти в меню? Если вы не вернётесь вовремя, драфт будет отменён без поражения."
        dialog.contentTable.add(label(explanation).apply { setWrap(true) }).width(850f).pad(24f)
        dialog.button("Остаться", false)
        dialog.button(if (session.connected && penalty) "Выйти с поражением" else if (session.connected) "Отменить драфт" else "В меню", true, skin.get("danger", TextButton.TextButtonStyle::class.java))
        exitDialog = dialog
        dialog.show(stage, null)
        dialog.setPosition((stage.width - dialog.width) / 2, (stage.height - dialog.height) / 2)
    }

    private fun submitted(version: Long) { selection.submitted(version); pendingAge = 0f; submittedStatus = session.status; signature = "" }
    private fun heroName(state: ClientDraftState, id: String) = state.catalog.firstOrNull { it.id == id }?.displayName ?: id
    private fun sideName(side: OnlineSide?) = when (side) { OnlineSide.WHITE -> "Белые"; OnlineSide.BLACK -> "Чёрные"; null -> "—" }
    private fun kindName(kind: OnlineDraftActionKind?) = if (kind == OnlineDraftActionKind.BAN) "БАН" else "ПИК"
    private fun seconds(ms: Long) = (ms.coerceAtLeast(0) + 999) / 1000
    override fun hide() { preparationView.cancelDrag(); super.hide() }
    override fun dispose() { preparationView.dispose(); artView.dispose(); if (!transferred) session.close(); super.dispose() }
}
