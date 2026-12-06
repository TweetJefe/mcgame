package org.mobachess.presentation.animation

import game.heroes.bolotnik.BolotnikAbility
import game.history.GameEvent
import game.state.GameSnapshot
import game.state.PieceState
import model.Position

class BolotnikAmbushFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? =
        createAll(event, before, after).firstOrNull()

    override fun createAll(event: GameEvent, before: GameSnapshot, after: GameSnapshot): List<SpriteEffect> {
        if (!event.isAbility(BolotnikAbility.AMBUSH)) return emptyList()
        val origin = event.from() ?: return emptyList()
        val actor = before.pieces()[event.actorId()]
        val hidden = after.pieces()[event.actorId()]?.status() == PieceState.Status.HIDDEN_BOG
        return (-1..1).mapNotNull { offset ->
            val column = origin.column + offset
            if (column !in 0..7) return@mapNotNull null
            SpriteEffect(Position(origin.row, column), DURATION, size = 125f, heightOffset = 48f,
                blendFrames = true, fadeInSeconds = .08f, subjectId = event.actorId(),
                pieceHold = if (offset == 0 && hidden && actor != null) SpritePieceHold(actor, 8) else null)
        }
    }

    companion object {
        const val PATH = "art/animations/bolotnik/bolotnik_ult.png"
        const val DURATION = 1.8f
    }
}
