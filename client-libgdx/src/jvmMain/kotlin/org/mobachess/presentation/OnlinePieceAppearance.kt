package org.mobachess.presentation

import game.heroes.HeroType
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlinePiece

/** Внешний вид зависит от получателя снимка, а не от того, чья сейчас очередь. */
object OnlinePieceAppearance {
    fun isIllusion(state: ClientGameState, piece: OnlinePiece): Boolean =
        piece.isIllusion || piece.heroId == HeroType.ILLUSION.name || state.final.illusions.any { it.pieceId == piece.id }

    fun displayed(state: ClientGameState, piece: OnlinePiece): OnlinePiece {
        if (piece.side == state.viewerSide) {
            return if (isIllusion(state, piece))
                piece.copy(heroId = HeroType.ILLUSION.name, heroName = "Иллюзия") else piece
        }
        // Современный сервер уже маскирует чужую копию; связь есть только в старых снимках.
        val origin = state.final.illusions.firstOrNull { it.pieceId == piece.id }
        val source = origin?.let { record -> state.pieces.firstOrNull { it.id == record.sourceId } } ?: return piece
        return piece.copy(heroId = source.heroId, heroName = source.heroName)
    }
}
