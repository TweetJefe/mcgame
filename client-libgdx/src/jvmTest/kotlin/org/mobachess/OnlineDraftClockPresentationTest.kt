package org.mobachess

import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.OnlineDraftClocks
import org.mobachess.match.state.OnlineSide
import org.mobachess.screen.OnlineDraftClockPresentation

class OnlineDraftClockPresentationTest {
    private fun clock(action: Long, white: Long = 60000, black: Long = 30000) =
        OnlineDraftClocks(action, mapOf(OnlineSide.WHITE to white, OnlineSide.BLACK to black), 15000)
    @Test fun actionTimeIsShownBeforeReserveAndRoundsUpPartialSeconds() {
        val view = OnlineDraftClockPresentation.from(clock(1001), OnlineSide.WHITE)
        assertEquals("На действие", view.label)
        assertEquals(2L, view.seconds)
        assertFalse(view.waitingForAutomaticChoice)
    }
    @Test fun zeroActionSwitchesToActiveSidesReserveCountdown() {
        val view = OnlineDraftClockPresentation.from(clock(0, black = 29999), OnlineSide.BLACK)
        assertEquals("Запас", view.label)
        assertEquals(30L, view.seconds)
        assertEquals(29L, OnlineDraftClockPresentation.from(clock(0, black = 29000), OnlineSide.BLACK).seconds)
        assertEquals(60L, OnlineDraftClockPresentation.from(clock(0), OnlineSide.WHITE).seconds)
    }
    @Test fun exhaustedActiveReserveWaitsForServerEvenWhenOpponentHasTime() {
        val view = OnlineDraftClockPresentation.from(clock(0, white = 0), OnlineSide.WHITE)
        assertEquals("Ожидаем автоматического выбора", view.label)
        assertNull(view.seconds)
        assertTrue(view.waitingForAutomaticChoice)
        assertTrue(OnlineDraftClockPresentation.from(clock(-1, white = -1), OnlineSide.WHITE).waitingForAutomaticChoice)
    }
    @Test fun missingExpectedSideDoesNotUseAnArbitraryReserve() {
        val clocks = clock(0).copy(reserveMs = java.util.Map.copyOf(clock(0).reserveMs))
        assertTrue(OnlineDraftClockPresentation.from(clocks, null).waitingForAutomaticChoice)
    }
}
