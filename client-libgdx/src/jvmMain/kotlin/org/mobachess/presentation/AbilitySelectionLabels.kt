package org.mobachess.presentation

import game.heroes.Abilities
import game.heroes.clownganger.ClowngangerAbility

/** Подсказки этапов не участвуют в проверке законности клеток. */
object AbilitySelectionLabels {
    fun first(ability: Abilities): String = if (ability == ClowngangerAbility.ILLUSION)
        "Выбери пустую клетку для иллюзии" else "Выбери цель: ${ability.displayName}"
    fun second(ability: Abilities): String = if (ability == ClowngangerAbility.ILLUSION)
        "Выбери клетку оригинала — можно взять фигуру" else "Теперь выбери клетку назначения"
}
