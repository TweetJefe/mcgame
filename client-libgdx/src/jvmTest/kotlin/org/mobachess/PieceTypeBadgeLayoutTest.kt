package org.mobachess

import org.junit.Assert.*
import org.junit.Test
import org.mobachess.render.PieceTypeBadgeLayout
import org.mobachess.render.Point

class PieceTypeBadgeLayoutTest {
    @Test fun usesCurrentChessBodyAndOmitsSpecialOrUnknownForms() {
        listOf("PAWN", "KNIGHT", "BISHOP", "ROOK", "QUEEN", "KING").forEach {
            assertEquals(it.lowercase(), PieceTypeBadgeLayout.spriteBody(it))
        }
        listOf("EGG", "WARD", "TREE", "SUPERNOVA", "").forEach {
            assertNull(PieceTypeBadgeLayout.spriteBody(it))
        }
    }

    @Test fun fitsBesideTheBaseAndFollowsPerspectiveWithoutDistortingSprite() {
        val anchor = Point(100f, 200f)
        val bounds = PieceTypeBadgeLayout.bounds(200, 400, anchor, .8f)
        assertEquals(.5f, bounds.width / bounds.height, .001f)
        assertTrue(bounds.x + bounds.width < anchor.x)
        assertTrue(bounds.y >= anchor.y)
        assertTrue(bounds.height <= 24f * .8f)
        assertTrue(bounds.width <= 18f * .8f)
        assertTrue(bounds.x >= anchor.x - 48f * .8f)
    }
}
