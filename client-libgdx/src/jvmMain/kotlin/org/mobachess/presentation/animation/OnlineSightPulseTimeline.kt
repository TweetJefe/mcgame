package org.mobachess.presentation.animation

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineBoardItem
import org.mobachess.match.state.OnlineMine
import org.mobachess.match.state.OnlineSquare
import kotlin.math.abs
import kotlin.math.max

/** Только показ уже разрешённых сервером объектов; правил видимости здесь нет. */
class OnlineSightPulseTimeline {
    data class Pulse(val sight: OnlineBoardItem, var age: Float = 0f) {
        val radius get() = (age / EXPAND_SECONDS).coerceIn(0f, 1f) * 3.5f
        val opacity get() = ((DURATION - age) / (DURATION - EXPAND_SECONDS)).coerceIn(0f, 1f)
    }
    private data class ObjectView(val square: OnlineSquare, val needsSight: Boolean)
    private data class Gate(var view: ObjectView, val sources: List<Pulse>, var appeared: Float? = null, var live: Boolean = true)
    private val pulses = mutableListOf<Pulse>()
    private val gates = mutableMapOf<String, Gate>()
    private var primed = false
    private var matchId: String? = null
    private var version = -1L
    val active: List<Pulse> get() = pulses.toList()

    fun reset() { pulses.clear(); gates.clear(); primed = false; matchId = null; version = -1 }
    private fun key(item: OnlineBoardItem) = "s:${item.owner}:${item.square}:${item.expiresOnTurn}"
    private fun key(mine: OnlineMine) = "m:${mine.casterId}:${mine.square}:${mine.plantedTurn}"
    private fun objects(state: ClientGameState): Map<String, ObjectView> = buildMap {
        state.pieces.forEach { put("p:${it.id}", ObjectView(it.position, it.revealedBySight)) }
        state.items.sights.forEach { put(key(it), ObjectView(it.square, it.revealedBySight)) }
        state.terrain.mines.forEach { put(key(it), ObjectView(it.square, it.revealedBySight)) }
    }
    fun accept(before: ClientGameState?, after: ClientGameState) {
        if (!primed || matchId != after.matchId || before == null) {
            reset(); primed = true; matchId = after.matchId; version = after.version; return
        }
        if (after.version <= version) return
        version = after.version
        val present = after.items.sights.map(::key).toSet()
        pulses.removeAll { key(it.sight) !in present }
        val previous = before.items.sights.map(::key).toSet()
        val added = after.items.sights.filter { it.owner == after.viewerSide && key(it) !in previous }.map(::Pulse)
        pulses.addAll(added)
        val oldObjects = objects(before)
        val current = objects(after)
        gates.forEach { (id, gate) ->
            val view = current[id]
            gate.live = view != null
            if (view != null) gate.view = view
        }
        gates.entries.removeAll { (_, gate) -> gate.live && (!gate.view.needsSight || gate.sources.none { it in pulses }) }
        current.forEach { (id, view) ->
            if (id !in oldObjects && view.needsSight) {
                val sources = added.filter { distance(it.sight.square, view.square) <= 3 }
                val alreadyCovered = after.items.sights.any {
                    it.owner == after.viewerSide && key(it) in previous && distance(it.square, view.square) <= 3
                }
                if (sources.isNotEmpty() && !alreadyCovered) gates[id] = Gate(view, sources)
            }
        }
        revealReached()
    }
    private fun revealReached() {
        gates.values.forEach { gate ->
            if (gate.live && gate.appeared == null && gate.sources.any {
                it in pulses && it.radius >= distance(it.sight.square, gate.view.square)
            }) gate.appeared = 0f
        }
    }
    fun update(delta: Float) {
        val dt = delta.coerceAtLeast(0f)
        gates.values.forEach { gate -> gate.appeared = gate.appeared?.plus(dt) }
        pulses.forEach { it.age += dt }
        revealReached()
        pulses.removeAll { it.age >= DURATION }
        gates.entries.removeAll { (_, gate) -> gate.sources.none { it in pulses } }
    }
    private fun alpha(id: String): Float = gates[id]?.let {
        if (!it.live) 0f else ((it.appeared ?: return 0f) / .14f).coerceIn(0f, 1f)
    } ?: 1f
    fun pieceAlpha(id: Int) = alpha("p:$id")
    fun sightAlpha(item: OnlineBoardItem) = alpha(key(item))
    fun mineAlpha(mine: OnlineMine) = alpha(key(mine))
    fun canTargetSquare(square: OnlineSquare) = gates.entries.none { (id, gate) ->
        gate.live && gate.view.square == square && alpha(id) <= 0f
    }
    companion object {
        const val EXPAND_SECONDS = .9f
        const val DURATION = 1.25f
        private fun distance(a: OnlineSquare, b: OnlineSquare) = max(abs(a.row-b.row), abs(a.column-b.column))
    }
}
