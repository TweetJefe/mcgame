package org.mobachess

import model.FigureColor
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mobachess.screen.DraftArtHero
import org.mobachess.screen.DraftPortraitStyle

class DraftPortraitStyleTest {
    private val free = DraftArtHero("ZEUS", "Зевс", "ROOK", legal = true, banned = false, pickedBy = null)

    @Test fun picksAreRelativeToViewerAndStableOnSharedScreen() {
        val black = free.copy(pickedBy = FigureColor.BLACK)
        val white = free.copy(pickedBy = FigureColor.WHITE)
        assertEquals(DraftPortraitStyle.ALLY, black.style(null, FigureColor.BLACK))
        assertEquals(DraftPortraitStyle.ENEMY, white.style(null, FigureColor.BLACK))
        assertEquals(DraftPortraitStyle.ALLY, white.style(null, null))
        assertEquals(DraftPortraitStyle.ENEMY, black.style(null, null))
    }

    @Test fun observerHasNoLegalListAndRestrictionsOverrideStaleSelection() {
        val viewer = FigureColor.BLACK
        assertEquals(DraftPortraitStyle.FREE, free.copy(legal = null).style(null, viewer))
        assertEquals(DraftPortraitStyle.FREE, free.style(null, viewer))
        assertEquals(DraftPortraitStyle.SELECTED, free.style(free.id, viewer))
        val locked = free.copy(legal = false)
        assertEquals(DraftPortraitStyle.LOCKED, locked.style(free.id, viewer))
        assertEquals(DraftPortraitStyle.BANNED, locked.copy(banned = true).style(free.id, viewer))
        val picked = locked.copy(pickedBy = FigureColor.WHITE)
        assertEquals(DraftPortraitStyle.ENEMY, picked.style(free.id, viewer))
    }
}
