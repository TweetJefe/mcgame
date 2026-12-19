package org.mobachess.presentation.animation

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlinePiece
import org.mobachess.match.state.OnlineSide

/** Появление новой пешки на доске. При подключении уже стоящие пешки сразу видны. */
class PocketWarriorAnimation {
    private data class Summon(val pawn: OnlinePiece, var age: Float = 0f)
    private val playing = mutableMapOf<Int, Summon>()
    private var matchId: String? = null

    fun reset() {
        playing.clear()
        matchId = null
    }

    fun accept(before: ClientGameState?, after: ClientGameState) {
        if (matchId != after.matchId || before?.matchId != after.matchId) {
            playing.clear()
            matchId = after.matchId
            return
        }
        if (after.version <= before.version) return
        playing.values.removeAll { summon ->
            after.pieces.none { it.id == summon.pawn.id && it.position == summon.pawn.position &&
                it.side == summon.pawn.side && it.pocketWarrior && !it.boxed && !it.potted && !it.tree }
        }
        for (piece in after.pieces) {
            if (!piece.pocketWarrior || piece.revealedBySight || before.pieces.any { it.id == piece.id }) continue
            // Воскрешённая Шивой пешка сохраняет шлем, но появляется через её собственный эффект.
            if (after.final.births.any { it.pieceId == piece.id }) continue
            playing[piece.id] = Summon(piece)
        }
    }

    fun update(delta: Float) {
        playing.values.removeAll {
            it.age += delta.coerceAtLeast(0f)
            it.age >= DURATION
        }
    }

    fun frame(pieceId: Int): Int? = playing[pieceId]?.let {
        (it.age * FRAME_COUNT / DURATION).toInt().coerceIn(0, FRAME_COUNT - 1)
    }

    companion object {
        const val GRID = 4
        const val FRAME_COUNT = GRID * GRID
        const val DURATION = .96f
        val paths = OnlineSide.entries.associateWith {
            "art/animations/items/pocket_warrior/pocket_warrior_${it.name.lowercase()}.png"
        }
    }
}
