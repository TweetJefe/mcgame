package org.mobachess.presentation.animation

import game.history.GameEvent
import game.state.GameSnapshot

/** Призыв ультой и пассивкой использует фактическую клетку рождения новой фигуры. */
class IzbaSummonEffectFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? {
        if (event.legacyKind() == GameEvent.Kind.YAGA_MATURE) {
            val id = event.actorId() ?: return null
            val old = before.pieces()[id] ?: return null
            val current = after.pieces()[id] ?: return null
            val square = event.to() ?: return null
            return SpriteEffect(square, DURATION, size = 140f, heightOffset = 62f,
                blendFrames = true, fadeInSeconds = .06f, fadeOutSeconds = .15f,
                modelChange = SpriteModelChange(old, current, 8))
        }
        if (event.legacyKind() != GameEvent.Kind.YAGA_BIRTH) return null
        val square = event.to() ?: return null
        val id = event.targetId() ?: return null
        return SpriteEffect(square, DURATION, size = 140f, heightOffset = 62f,
            blendFrames = true, fadeInSeconds = .06f, fadeOutSeconds = .15f, subjectId = id)
    }

    companion object {
        const val PATH = "art/animations/izba/izba_summons_baba.png"
        const val DURATION = 1.7f
        // На восьмом кадре плотный вихрь перекрывает появляющуюся Бабу-ягу.
        private const val REVEAL_SECONDS = DURATION * 7f / 15f
        fun isRevealed(id: Long, effects: List<PlayingSpriteEffect>): Boolean =
            effects.none { it.effect.subjectId == id && it.localAge < REVEAL_SECONDS }
    }
}
