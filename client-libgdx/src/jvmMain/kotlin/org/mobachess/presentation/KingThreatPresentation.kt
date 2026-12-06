package org.mobachess.presentation

import game.heroes.HeroActionContext
import game.heroes.HeroRegistry
import game.state.GameMode
import game.state.GameSnapshot
import model.FigureColor
import model.Position
import model.figures.King
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSide
import rules.moba.AttackRules
import rules.standard.MoveValidator

data class KingThreatNotice(val text: String, val squares: List<Position>, val mate: Boolean = false)

/** Онлайн-шах приходит с сервера; из видимой части доски его вычислять нельзя. */
object KingThreatPresentation {
    fun online(state: ClientGameState?): KingThreatNotice? {
        state ?: return null
        val mate = state.outcome.finished && state.outcome.reason == "CHECKMATE"
        if (state.outcome.finished && !mate) return null
        val sides = if (mate) setOfNotNull(state.outcome.winner?.let {
            if (it == OnlineSide.WHITE) OnlineSide.BLACK else OnlineSide.WHITE
        }) else state.checkedSides
        if (!mate && sides.isEmpty()) return null
        val text = if (mate) "Мат • " + when (state.outcome.winner) {
            state.viewerSide -> "Вы победили"
            null -> "Партия завершена"
            else -> "Вы проиграли"
        } else checkText(sides.map { it.name }.toSet())
        return KingThreatNotice(text, state.pieces.filter { it.body == "KING" && it.side in sides }
            .map { Position(it.position.row, it.position.column) }, mate)
    }

    fun local(state: GameSnapshot): KingThreatNotice? {
        val mate = state.outcome().isFinished && state.outcome().reason().name == "CHECKMATE"
        if (state.outcome().isFinished && !mate) return null
        val context = HeroActionContext(state.field(), state.pieces(), state.turn().number(), state.mechanics(),
            HeroRegistry.fromRules(state.heroRules()).mechanics())
        val sides = if (mate) setOf(if (state.outcome().winner() == FigureColor.WHITE) FigureColor.BLACK else FigureColor.WHITE)
            else setOf(FigureColor.WHITE, FigureColor.BLACK).filter { side ->
                if (state.mode() == GameMode.MOBA) AttackRules.isInCheck(state.field().gameField, context, side)
                else MoveValidator.isInCheck(state.field().gameField, side)
            }.toSet()
        if (!mate && sides.isEmpty()) return null
        val text = if (mate) "Мат • Победили " + if (state.outcome().winner() == FigureColor.WHITE) "белые" else "чёрные"
            else checkText(sides.map { it.name }.toSet())
        return KingThreatNotice(text, state.pieces().values.filter {
            it.position() != null && it.type() == King::class.java && it.color() in sides
        }.map { it.position() }, mate)
    }

    private fun checkText(sides: Set<String>) = when (sides) {
        setOf("WHITE") -> "Шах белому королю"
        setOf("BLACK") -> "Шах чёрному королю"
        else -> "Шах обоим королям"
    }
}
