package org.mobachess.transport.game

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSide
import java.util.concurrent.TimeUnit

/** Сравнение разрешённых проекций одного получателя; clock проверяется с измеренным downtime отдельно. */
internal object OnlineRecoveryChecks {
    fun sameConfirmed(before:ClientGameState,after:ClientGameState) {
        check(before.matchId==after.matchId && before.version==after.version) { "Recovery changed match or version" }
        check(before.phase==after.phase && before.viewerSide==after.viewerSide && before.activeSide==after.activeSide && before.turnNumber==after.turnNumber) { "Recovery changed phase/side/turn" }
        check(before.moveUsed==after.moveUsed && before.abilityUsed==after.abilityUsed && before.outcome==after.outcome) { "Recovery changed budget/outcome" }
        check(before.pieces==after.pieces) { "Recovery changed public pieces or stable opaque IDs" }
        check(before.events==after.events && before.economy==after.economy) { "Recovery changed history/economy" }
        check(before.lightning==after.lightning && before.terrain==after.terrain && before.life==after.life && before.final==after.final) { "Recovery changed effects or private projection" }
    }
    fun pausedClock(before:ClientGameState,after:ClientGameState,elapsedMs:Long,downtimeMs:Long) {
        require(downtimeMs>=0 && elapsedMs>=0)
        val beforeActive=if(before.activeSide==OnlineSide.WHITE) before.clock.whiteNs else before.clock.blackNs
        val afterActive=if(after.activeSide==OnlineSide.WHITE) after.clock.whiteNs else after.clock.blackNs
        val beforeInactive=if(before.activeSide==OnlineSide.WHITE) before.clock.blackNs else before.clock.whiteNs
        val afterInactive=if(after.activeSide==OnlineSide.WHITE) after.clock.blackNs else after.clock.whiteNs
        check(before.clock.runningSide==after.clock.runningSide) { "Recovery changed running clock side" }
        check(beforeInactive==afterInactive) { "Inactive clock changed across restart" }
        val loss=beforeActive-afterActive
        check(loss>=-TimeUnit.MILLISECONDS.toNanos(500)) { "Recovery added time: $loss ns" }
        val allowed=TimeUnit.MILLISECONDS.toNanos((elapsedMs-downtimeMs).coerceAtLeast(0)+2500)
        check(loss<=allowed) { "Downtime consumed running clock: loss=$loss ns; allowed=$allowed ns; downtime=$downtimeMs ms" }
    }
}
