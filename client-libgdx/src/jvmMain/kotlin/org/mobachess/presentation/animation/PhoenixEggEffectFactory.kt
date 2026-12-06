package org.mobachess.presentation.animation

import game.heroes.phoenix.PhoenixMechanic
import game.history.GameEvent
import game.state.GameSnapshot

/** Сгорание меняет рисунок на яйцо под плотным пламенем восьмого кадра. */
class PhoenixEggEffectFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? {
        if (!event.isEffect(PhoenixMechanic.EGG)) return null
        val id = event.actorId() ?: return null
        val old = before.pieces()[id] ?: return null
        val egg = after.pieces()[id] ?: return null
        val square = event.to() ?: return null
        return SpriteEffect(square, 1.7f, size = 150f, heightOffset = 66f,
            blendFrames = true, fadeInSeconds = .06f, fadeOutSeconds = .18f,
            modelChange = SpriteModelChange(old, egg, 8))
    }

    companion object { const val PATH = "art/animations/phoenix/phoenix_ult.png" }
}
