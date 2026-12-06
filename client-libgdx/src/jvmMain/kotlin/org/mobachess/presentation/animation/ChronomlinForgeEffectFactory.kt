package org.mobachess.presentation.animation

import game.heroes.chronomlin.ChronomlinAbility
import game.history.GameEvent
import game.mechanics.PieceBodyHistory
import game.state.GameSnapshot

/** Пресс и смена модели читают подтверждённую эволюцию, в том числе украденную Ginseng. */
class ChronomlinForgeEffectFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? {
        if (!event.isAbility(ChronomlinAbility.EVOLVE)) return null
        val actorId = event.actorId() ?: return null
        val square = event.from() ?: return null
        val actor = after.pieces()[actorId] ?: return null
        val history = PieceBodyHistory.forPieces(after, setOf(actorId))
        val previous = actor.placed(square, history.before(actorId, event.sequence()))
        val upgraded = actor.placed(square, history.before(actorId, event.sequence() + 1))
        return SpriteEffect(square, DURATION, size = 160f, heightOffset = 80f,
            modelChange = SpriteModelChange(previous, upgraded, REVEAL_FRAME),
            fadeInSeconds = .025f, fadeOutSeconds = .25f, blendFrames = true,
            verticalMotion = ChronomlinPressMotion)
    }

    companion object {
        const val PATH = "art/animations/chronomlin/chrono_ult_sprite.png"
        const val DURATION = 1.6f
        const val REVEAL_FRAME = 12
    }
}

/** Ускорение к удару и быстрый плавный отскок, поверх движения в самом спрайтшите. */
private object ChronomlinPressMotion : SpriteVerticalMotion {
    override fun offset(progress: Float): Float {
        val reveal = (ChronomlinForgeEffectFactory.REVEAL_FRAME - 1) / 16f
        return when {
            // Короткий замах и резкий разгон: контакт через 0,16 секунды вместо 0,48.
            progress < .10f -> {
                val t = (progress / .10f).coerceIn(0f, 1f)
                220f * (1f - t * t * t * t)
            }
            progress >= reveal -> {
                val t = ((progress - reveal) / .15f).coerceIn(0f, 1f)
                180f * t * t * (3f - 2f * t)
            }
            else -> 0f
        }
    }
}
