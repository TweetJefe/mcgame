package org.mobachess.presentation.animation

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineEvent

/** Обе траектории равноправны. Сервер не раскрывает, кому принадлежит каждая клетка. */
object OnlineClownSplit {
    const val EFFECT = "clown.split"

    fun create(event: OnlineEvent, before: ClientGameState?, after: ClientGameState): OnlineAbilityTimeline.TerrainPlaying? {
        val from = event.from ?: return null
        val source = before?.pieces?.singleOrNull { it.position == from } ?: return null
        if (source.side == after.viewerSide || before.viewerSide != after.viewerSide) return null
        val cells = OnlineLifeEvents.cells(event)
        if (cells.size != 2 || cells[0] == cells[1] || from in cells) return null
        val pair = cells.map { cell ->
            after.pieces.singleOrNull { it.position == cell && it.side == source.side &&
                it.heroId == source.heroId && it.body == source.body } ?: return null
        }
        return OnlineAbilityTimeline.TerrainPlaying(event, EFFECT, null, from, null, cells,
            priorActor = source, resultingSubjects = pair)
    }

    fun isCurrent(effect: OnlineAbilityTimeline.TerrainPlaying, state: ClientGameState): Boolean =
        effect.resultingSubjects.all { landing ->
            state.pieces.any { it.id == landing.id && it.position == landing.position &&
                it.heroId == landing.heroId && it.body == landing.body && it.boxed == landing.boxed &&
                it.potted == landing.potted && it.tree == landing.tree }
        }
}
