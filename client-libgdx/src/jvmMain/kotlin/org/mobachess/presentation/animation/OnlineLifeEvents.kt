package org.mobachess.presentation.animation

import org.mobachess.match.state.OnlineEvent
import org.mobachess.match.state.OnlineSquare

/** Только явные серверные координаты. Закрытое состояние ГСЧ не требуется для рисования. */
object OnlineLifeEvents {
    data class Placement(val id: Int, val from: OnlineSquare, val to: OnlineSquare)
    val abilities = setOf("SUMMON_YAGA", "leshy.vine", "leshy.forest", "phoenix.rebirth", "supernova.pull", "supernova.shuffle")
    val effects = setOf("legacy.yaga_birth", "legacy.yaga_mature", "leshy.planted", "leshy.wooded",
        "leshy.expired", "phoenix.egg", "phoenix.hatch", "phoenix.lost", "phoenix.return",
        "supernova.pull", "supernova.shuffle")
    fun placements(event: OnlineEvent): List<Placement> = java.util.List.copyOf(
        event.effectAttributes["placements"]?.takeIf { it.isNotEmpty() }?.split(';')?.mapNotNull { encoded ->
            val values = encoded.split(',').map { it.toIntOrNull() }
            if (values.size != 5 || values.any { it == null }) return@mapNotNull null
            val v = values.map { requireNotNull(it) }
            if (v[0] < 1 || v.drop(1).any { it !in 0..7 }) return@mapNotNull null
            Placement(v[0], OnlineSquare(v[1], v[2]), OnlineSquare(v[3], v[4]))
        } ?: emptyList())
    fun cells(event: OnlineEvent): List<OnlineSquare> = java.util.List.copyOf(
        event.effectAttributes["cells"]?.takeIf { it.isNotEmpty() }?.split(';')?.mapNotNull { encoded ->
            val values = encoded.split(',').map { it.toIntOrNull() }
            if (values.size != 2 || values.any { it == null || it !in 0..7 }) null
            else OnlineSquare(requireNotNull(values[0]), requireNotNull(values[1]))
        } ?: emptyList())
}