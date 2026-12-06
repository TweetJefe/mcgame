package org.mobachess

import org.junit.Assert.*
import org.junit.Test
import org.mobachess.screen.PendingResultPoll

class PendingResultPollTest {
    @Test fun pollingNeverOverlapsRequestsAndHasFiniteAttempts() {
        val poll = PendingResultPoll(0)
        assertFalse(poll.shouldRequest(1_000_000_000, false, true))
        assertFalse(poll.shouldRequest(2_000_000_000, true, true))
        for (attempt in 1..10) {
            val now = attempt * 2_000_000_000L
            assertTrue(poll.shouldRequest(now, false, true))
            assertFalse(poll.shouldRequest(now, false, true))
        }
        assertEquals(10, poll.attempts)
        assertFalse(poll.active)
        assertFalse(poll.shouldRequest(25_000_000_000, false, true))
    }

    @Test fun timeoutLogoutAndClosedScreenStopFutureQueries() {
        val timed = PendingResultPoll(0)
        assertFalse(timed.shouldRequest(30_000_000_000, false, true))
        assertFalse(timed.active)
        val logout = PendingResultPoll(0)
        assertFalse(logout.shouldRequest(2_000_000_000, false, false))
        assertFalse(logout.shouldRequest(4_000_000_000, false, true))
        val closed = PendingResultPoll(0)
        closed.stop()
        assertFalse(closed.shouldRequest(2_000_000_000, false, true))
    }
}
