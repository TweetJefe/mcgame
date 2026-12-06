package org.mobachess.presentation.animation

import game.heroes.kikimora.KikimoraAbility
import game.history.GameEvent
import game.state.GameSnapshot

class KikimoraPotEffectFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? {
        if (!event.isAbility(KikimoraAbility.CLAY_POT)) return null
        val id = event.targetId() ?: return null
        val previous = before.pieces()[id] ?: return null
        val current = after.pieces()[id] ?: return null
        val square = event.to() ?: previous.position() ?: return null
        if (!current.isPotted) return null
        return SpriteEffect(square, DURATION, size = 160f, heightOffset = 78f,
            modelChange = SpriteModelChange(previous, current, REVEAL_FRAME),
            blendFrames = true, fadeOutSeconds = .2f, subjectId = id)
    }

    companion object {
        const val PATH = "art/animations/kikimora/kiki_ult_sprite.png"
        const val MODEL_PATH = "art/heroes/kikimora/pot.png"
        const val DURATION = 1.6f
        const val REVEAL_FRAME = 9
    }
}
