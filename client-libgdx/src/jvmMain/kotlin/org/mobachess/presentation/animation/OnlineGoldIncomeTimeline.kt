package org.mobachess.presentation.animation

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSide

/** Положительная разница подтверждённого собственного баланса; начальный снимок — без награды. */
class OnlineGoldIncomeTimeline {
    data class Playing(var age: Float = 0f)
    private val playing = mutableListOf<Playing>()
    val active: List<Playing> get() = playing.toList()
    private var primed = false
    private var matchId: String? = null
    private var side: OnlineSide? = null
    private var version = -1L
    private var balance = 0

    fun reset() { playing.clear(); primed = false; matchId = null; side = null; version = -1 }
    fun accept(before: ClientGameState?, after: ClientGameState) {
        val current = if (after.viewerSide == OnlineSide.WHITE) after.economy.whiteHalves else after.economy.blackHalves
        if (!primed || before == null || matchId != after.matchId || side != after.viewerSide) {
            playing.clear(); primed = true; matchId = after.matchId; side = after.viewerSide
            version = after.version; balance = current; return
        }
        if (after.version <= version) return
        if (current > balance) {
            if (playing.size >= 4) playing.removeAt(0)
            playing.add(Playing())
        }
        version = after.version; balance = current
    }
    fun update(delta: Float) {
        playing.forEach { it.age += delta.coerceAtLeast(0f) }
        playing.removeAll { it.age >= BountyCoinAnimation.DURATION }
    }
}
