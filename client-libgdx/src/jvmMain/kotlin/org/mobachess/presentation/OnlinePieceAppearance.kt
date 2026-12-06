package org.mobachess.presentation

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlinePiece

/** Только внешний вид из разрешённых клиенту данных, без восстановления скрытых источников. */
object OnlinePieceAppearance {
    fun displayed(state: ClientGameState,piece: OnlinePiece): OnlinePiece {
        val origin = state.final.illusions.firstOrNull { it.pieceId == piece.id } ?: return piece
        val source = state.pieces.firstOrNull { it.id == origin.sourceId } ?: return piece
        return piece.copy(heroId=source.heroId,heroName=source.heroName)
    }
}
