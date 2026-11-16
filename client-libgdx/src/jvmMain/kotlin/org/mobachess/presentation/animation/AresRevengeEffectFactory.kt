package org.mobachess.presentation.animation

import game.history.GameEvent
import game.state.GameSnapshot

/** Реакция уже завершилась в движке; клетка берётся из события, даже если обе фигуры погибли. */
class AresRevengeEffectFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? {
        if (event.legacyKind() != GameEvent.Kind.ARES_REVENGE) return null
        val square = event.to() ?: return null
        val victim = after.pieces()[event.targetId()]?.takeIf { it.isRemoved }
        val hold = victim?.let { SpritePieceHold(it.placed(square, it.type()), hideAtFrame = 9) }
        return SpriteEffect(square, duration = DURATION, size = 128f, heightOffset = 60f,
            opacity = .85f, fadeInSeconds = .16f, fadeOutSeconds = .28f, blendFrames = true,
            pieceHold = hold)
    }

    companion object {
        const val PATH = "art/animations/ares/ares_ult_sprite.png"
        const val DURATION = 1.6f
    }
}
