package org.mobachess

import model.Position
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.presentation.PreparationDragState

class PreparationDragTest {
    private val square = Position(0, 0)

    @Test fun onlyLegalReleaseProducesPlacement() {
        val drag = PreparationDragState()
        assertTrue(drag.begin("ROOK", 0, 12f, 20f, setOf(square)))
        drag.move(0, 50f, 60f)
        assertEquals(50f, drag.x)
        assertEquals(setOf(square), drag.targets)
        val drop = drag.release(0, square, setOf(square), true)!!
        assertEquals("ROOK", drop.heroId); assertEquals(square, drop.square)
        assertNull(drag.heroId); assertTrue(drag.targets.isEmpty())
        assertNull(drag.release(0, square, setOf(square), true))
    }

    @Test fun illegalDropAndRemovedTargetsNeverSubmit() {
        val drag = PreparationDragState()
        for (destination in listOf(null, Position(3, 3), square)) {
            assertTrue(drag.begin("ROOK", 0, 0f, 0f, setOf(square)))
            val allowed = if (destination == square) emptySet() else setOf(square)
            assertNull(drag.release(0, destination, allowed, true))
            assertNull(drag.heroId)
        }
    }

    @Test fun pauseAndCancellationInvalidateRelease() {
        val drag = PreparationDragState()
        drag.begin("ROOK", 0, 0f, 0f, setOf(square))
        assertNull(drag.release(0, square, setOf(square), false))
        drag.begin("ROOK", 0, 0f, 0f, setOf(square))
        drag.cancel()
        assertNull(drag.release(0, square, setOf(square), true))
    }

    @Test fun secondPointerCannotStealOrDropHeldHero() {
        val drag = PreparationDragState()
        assertFalse(drag.begin("ROOK", 0, 0f, 0f, emptySet()))
        assertTrue(drag.begin("ROOK", 0, 12f, 20f, setOf(square)))
        assertFalse(drag.begin("PAWN", 1, 0f, 0f, setOf(square)))
        drag.move(1, 100f, 200f)
        assertEquals(12f, drag.x)
        assertNull(drag.release(1, square, setOf(square), true))
        assertEquals("ROOK", drag.heroId)
        assertNotNull(drag.release(0, square, setOf(square), true))
    }
}
