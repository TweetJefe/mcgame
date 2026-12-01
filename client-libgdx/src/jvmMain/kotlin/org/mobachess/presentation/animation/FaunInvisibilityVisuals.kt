package org.mobachess.presentation.animation

import game.heroes.faun.FaunAbility
import game.heroes.faun.FaunView
import game.history.GameEvent
import game.state.GameSnapshot
import game.state.PieceState

class FaunInvisibilityEffectFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? {
        if (!event.isAbility(FaunAbility.INVISIBILITY)) return null
        val square = event.from() ?: return null
        val id = event.actorId() ?: return null
        return SpriteEffect(square, FaunInvisibilityVisuals.DURATION, size = 160f, heightOffset = 72f,
            fadeInSeconds = .05f, fadeOutSeconds = .2f, blendFrames = true, subjectId = id)
    }
}

/** Визуальное запаздывание скрытия не изменяет игровую невидимость и правила выбора целей. */
object FaunInvisibilityVisuals {
    const val PATH = "art/animations/faun/faun_ult_sprite.png"
    const val DURATION = 1.6f
    const val CONCEAL_FRAME = 7
    const val OWNER_OPACITY = .55f

    fun opacity(state: GameSnapshot, piece: PieceState, effects: List<PlayingSpriteEffect>): Float {
        if (piece.position() == null) return 0f
        if (!state.faun().invisible().containsKey(piece.id())) return if (FaunView.visible(state, piece)) 1f else 0f
        val transition = effects.lastOrNull { it.effect.subjectId == piece.id() && it.effect.square == piece.position() }
        if (transition != null && transition.visible && transition.frameIndex(16) + 1 < CONCEAL_FRAME) return 1f
        if (piece.color() == state.active()) return OWNER_OPACITY
        // Лотус раскрывает модель, но не снимает сам эффект невидимости.
        return if (FaunView.visible(state, piece)) 1f else 0f
    }
}
