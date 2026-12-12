package org.mobachess.screen

import game.draft.DraftRole
import game.draft.MatchDraft
import game.heroes.HeroType
import model.FigureColor
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.HeroCatalog
import org.mobachess.session.DraftSession

/** Драфт и расстановка обеих сторон; право на действие определяет сессия. */
class DraftScreen(assets: GameAssets, navigation: ScreenNavigation, private val catalog: HeroCatalog,
                  val session: DraftSession, private val onHandoff: () -> Unit = {}) : SimpleScreen(assets, navigation) {
    private var selected: HeroType? = null
    private var displayedStep = -1
    private var side = FigureColor.WHITE
    private var signature = ""
    private var openingMatch = false
    private var notice = ""
    private val artView = DraftArtView(assets, skin, { id ->
        selected = HeroType.valueOf(id); notice = ""; signature = ""
    }, {
        selected?.let { hero ->
            notice = if (session.choose(hero) == MatchDraft.Result.SUCCESS) "" else "Выберите доступного героя"
            selected = null; signature = ""
        }
    }, navigation::menu)
    private val preparationView = PreparationBoardView(assets, skin,
        enabled = { session.snapshot().phase() == MatchDraft.Phase.PREPARATION },
        targets = { id -> session.placementTargets(side, HeroType.valueOf(id)).toSet() },
        select = { notice = "" },
        place = { id, square ->
            val result = session.place(side, HeroType.valueOf(id), square)
            notice = if (result == MatchDraft.Result.SUCCESS) "${catalog.name(HeroType.valueOf(id))}: ${'a' + square.column}${square.row + 1}"
                else "Расстановка уже изменилась — попробуйте ещё раз"
            result == MatchDraft.Result.SUCCESS
        },
        clear = { id -> session.clear(side, HeroType.valueOf(id)) == MatchDraft.Result.SUCCESS },
        back = navigation::menu,
        changeSide = { value -> side = value; notice = "" })

    init {
        root.isVisible = false
        stage.addActor(artView)
        stage.addActor(preparationView)
        refresh(session.snapshot())
    }

    private fun sideName(value: FigureColor) = if (value == FigureColor.WHITE) "Белые" else "Чёрные"
    private fun seconds(nanos: Long) = ((nanos + 999_999_999L) / 1_000_000_000L).coerceAtLeast(0)

    override fun update(delta: Float) {
        val state = session.tick()
        if (state.phase() == MatchDraft.Phase.COMPLETE) {
            preparationView.cancelDrag()
            if (!openingMatch) { openingMatch = true; navigation.match(session.startMatch()) }
            return
        }
        refresh(state)
    }

    private fun refresh(state: MatchDraft.Snapshot) {
        val preparing = state.phase() == MatchDraft.Phase.PREPARATION
        artView.isVisible = !preparing
        preparationView.isVisible = preparing
        if (preparing) {
            preparationView.clock(seconds(state.preparationNanos()))
            preparationView.notice(notice.ifBlank { "Можно перетаскивать уже поставленных героев.\n\nПо окончании времени оставшиеся будут расставлены автоматически." })
            preparationView.present(PreparationBoardState(side,
                state.rosters().getValue(side).map { hero -> PreparationHero(hero.name, catalog.name(hero),
                    DraftRole.of(state.catalog().definition(hero)).name) },
                state.assignments().map { (square, hero) -> PreparationAssignment(hero.name,
                    if (square.row < 4) FigureColor.WHITE else FigureColor.BLACK, square) }, true))
            return
        }
        preparationView.cancelDrag()
        // По таймеру шаг может смениться без нажатия кнопки подтверждения.
        if (displayedStep != state.step()) {
            if (displayedStep >= 0 && MatchDraft.order()[displayedStep].side() != state.expected().side()) onHandoff()
            displayedStep = state.step()
            selected = null
        }
        val action = state.expected()
        artView.clocks("${sideName(action.side())} • ${if (action.kind() == MatchDraft.Kind.BAN) "БАН" else "ПИК"} • ${state.step() + 1}/16",
            seconds(state.actionNanos()).toString(),
            "Запас белых: ${seconds(state.reserveNanos().getValue(FigureColor.WHITE))} с\nЗапас чёрных: ${seconds(state.reserveNanos().getValue(FigureColor.BLACK))} с")
        val key = "${state.step()}:$selected:$notice"
        if (signature == key) return
        signature = key
        val available = session.available().toSet()
        val heroes = state.catalog().heroes().map { hero ->
            DraftArtHero(hero.name, catalog.name(hero), DraftRole.of(state.catalog().definition(hero)).name,
                hero in available, hero in state.bans(), state.rosters().entries.firstOrNull { hero in it.value }?.key)
        }
        artView.refresh(heroes, MatchDraft.order().map { DraftArtStep(it.side() == FigureColor.WHITE, it.kind() == MatchDraft.Kind.BAN) },
            state.actions().map { DraftArtAction(it.index(), it.hero().name) },
            selected?.name, state.step(), action.kind() == MatchDraft.Kind.BAN, true, notice)
    }

    override fun hide() { preparationView.cancelDrag(); super.hide() }
    override fun dispose() { preparationView.dispose(); artView.dispose(); super.dispose() }
}
