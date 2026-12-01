package org.mobachess.presentation.animation

import game.heroes.clownganger.ClownView
import game.heroes.clownganger.ClowngangerAbility
import game.history.GameEvent
import game.state.GameSnapshot

/** Подмена рисунка происходит внутри плотного облака, не меняя состояние партии. */
class ClownBoxEffectFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? {
        if (!event.isAbility(ClowngangerAbility.BOX)) return null
        val id = event.targetId() ?: return null
        val previous = before.pieces()[id] ?: return null
        val current = after.pieces()[id] ?: return null
        if (!current.isBoxed || previous.isBoxed) return null
        val square = current.position() ?: return null
        return SpriteEffect(square, DURATION, size = 200f, heightOffset = 70f,
            modelChange = SpriteModelChange(ClownView.displayed(before, previous),
                ClownView.displayed(after, current), REVEAL_FRAME),
            subjectId = id)
    }

    companion object {
        const val PATH = "art/animations/clownganger/clownganger_skill.png"
        const val MODEL_PATH = "art/heroes/clownganger/clownganger_box.png"
        const val DURATION = 1.6f
        // 4 x 4, слева направо: на седьмом кадре облако закрывает тело целиком.
        const val REVEAL_FRAME = 7
    }
}
