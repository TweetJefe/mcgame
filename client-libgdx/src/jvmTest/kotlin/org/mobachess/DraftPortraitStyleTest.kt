package org.mobachess

import model.FigureColor
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mobachess.screen.DraftArtHero
import org.mobachess.screen.DraftPortraitStyle

class DraftPortraitStyleTest {
    private val free = DraftArtHero("ZEUS", "Зевс", "ROOK", available = false, banned = false, pickedBy = null)

    @Test fun picksAreRelativeToViewerAndStableOnSharedScreen() {
        val black = free.copy(pickedBy = FigureColor.BLACK)
        val white = free.copy(pickedBy = FigureColor.WHITE)
        assertEquals(DraftPortraitStyle.ALLY, black.style(null, FigureColor.BLACK))
        assertEquals(DraftPortraitStyle.ENEMY, white.style(null, FigureColor.BLACK))
        assertEquals(DraftPortraitStyle.ALLY, white.style(null, null))
        assertEquals(DraftPortraitStyle.ENEMY, black.style(null, null))
    }

    @Test fun commandAvailabilityDoesNotChangePoolAndConfirmedActionsOverrideSelection() {
        assertEquals(DraftPortraitStyle.FREE, free.style(null, FigureColor.BLACK))
        assertEquals(DraftPortraitStyle.FREE, free.copy(available = true).style(null, FigureColor.BLACK))
        assertEquals(DraftPortraitStyle.SELECTED, free.style(free.id, FigureColor.BLACK))
        assertEquals(DraftPortraitStyle.BANNED, free.copy(banned = true).style(free.id, FigureColor.BLACK))
        val picked = free.copy(pickedBy = FigureColor.WHITE)
        assertEquals(DraftPortraitStyle.ENEMY, picked.style(free.id, FigureColor.BLACK))
    }
}
