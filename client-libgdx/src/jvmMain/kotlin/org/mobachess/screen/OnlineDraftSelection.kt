package org.mobachess.screen

import org.mobachess.match.state.ClientDraftState
import org.mobachess.match.state.OnlineDraftPhase
import org.mobachess.match.state.OnlineSquare

/** Выбор интерфейса не меняет подтверждённый снимок и удерживает команду до новой ревизии. */
class OnlineDraftSelection {
    var heroId: String? = null; private set
    private var revision: Long? = null
    private var phase: OnlineDraftPhase? = null
    private var pendingRevision: Long? = null
    val pending get() = pendingRevision != null

    fun accept(state: ClientDraftState) {
        if (revision != state.version || phase != state.phase) {
            revision = state.version; phase = state.phase; pendingRevision = null
            val own = state.rosters[state.viewerSide].orEmpty()
            if (state.phase != OnlineDraftPhase.PREPARATION || heroId?.let { it !in own } != false) heroId = null
        }
    }
    fun select(heroId: String) { if (!pending) this.heroId = heroId }
    fun submitted(version: Long) { pendingRevision = version }
    fun rejected() { pendingRevision = null }
    fun legalTargets(state: ClientDraftState): List<OnlineSquare> {
        val selected = heroId ?: return emptyList()
        return if (!pending && state.phase == OnlineDraftPhase.PREPARATION && selected in state.rosters[state.viewerSide].orEmpty())
            state.placementTargets[selected].orEmpty() else emptyList()
    }
}
