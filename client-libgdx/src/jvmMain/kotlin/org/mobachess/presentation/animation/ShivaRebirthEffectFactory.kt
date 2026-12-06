package org.mobachess.presentation.animation

import game.creation.CreationMechanic
import game.heroes.shiva.ShivaMechanic
import game.history.GameEvent
import game.state.GameSnapshot

/** Каждая новая жизнь получает эффект на своей клетке рождения, даже если уже перемещена. */
class ShivaRebirthEffectFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? =
        createAll(event, before, after).firstOrNull()

    override fun createAll(event: GameEvent, before: GameSnapshot, after: GameSnapshot): List<SpriteEffect> {
        if (!event.isEffect(ShivaMechanic.REVIVED)) return emptyList()
        val revival = ShivaMechanic.REVIVED.type().cast(event.effect().data())
        val births = after.mechanics().get(CreationMechanic.KEY).births()
        return revival.lives().mapNotNull { id ->
            val birth = births[id] ?: return@mapNotNull null
            SpriteEffect(birth.square(), DURATION, size = 160f, heightOffset = 64f,
                blendFrames = true, fadeInSeconds = .06f, fadeOutSeconds = .2f, subjectId = id)
        }
    }

    companion object {
        const val PATH = "art/animations/shiva/shiva_ult.png"
        const val DURATION = 1.6f
        // Восьмой кадр: световой столб уже закрывает появляющуюся модель.
        const val REVEAL_SECONDS = DURATION * 7f / 15f

        fun isRevealed(id: Long, effects: List<PlayingSpriteEffect>): Boolean =
            effects.none { it.effect.subjectId == id && it.localAge < REVEAL_SECONDS }
    }
}
