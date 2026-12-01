package org.mobachess.presentation.animation

import game.heroes.phoenix.PhoenixMechanic
import game.history.GameEvent
import game.state.GameSnapshot

/** Вылупление сохраняет яйцо на экране до плотной фазы огненного вихря. */
class PhoenixHatchEffectFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? {
        if (!event.isEffect(PhoenixMechanic.HATCH)) return null
        val id = event.actorId() ?: return null
        val egg = before.pieces()[id] ?: return null
        val supernova = after.pieces()[id] ?: return null
        val square = event.to() ?: return null
        return SpriteEffect(square, 1.8f, size = 170f, heightOffset = 66f,
            blendFrames = true, fadeInSeconds = .08f, fadeOutSeconds = .18f,
            modelChange = SpriteModelChange(egg, supernova, 8))
    }

    companion object { const val PATH = "art/animations/phoenix/egg_tosupernova_sprite.png" }
}
