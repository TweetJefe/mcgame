package org.mobachess

import org.junit.Assert.*
import org.junit.Test
import org.mobachess.render.BoardCoordinatesLayout
import org.mobachess.render.BoardCoordinatesLayout.Edge
import org.mobachess.render.BoardGeometry

class BoardCoordinatesLayoutTest {
    @Test fun whiteViewNamesAllEightFilesAndRanksOnBothRims() {
        val labels = BoardCoordinatesLayout.labels(BoardGeometry())
        assertEquals(32, labels.size)
        listOf(Edge.NEAR, Edge.FAR).forEach { edge ->
            assertEquals(('a'..'h').map(Char::toString), labels.filter { it.edge == edge }.map { it.text })
        }
        listOf(Edge.LEFT, Edge.RIGHT).forEach { edge ->
            assertEquals((1..8).map(Int::toString), labels.filter { it.edge == edge }.map { it.text })
        }
    }

    @Test fun blackViewReversesNamesWithoutMovingPhysicalLabelPositions() {
        val normal = BoardCoordinatesLayout.labels(BoardGeometry())
        val flipped = BoardCoordinatesLayout.labels(BoardGeometry().apply { flipped = true })
        assertEquals(normal.map { it.center }, flipped.map { it.center })
        listOf(Edge.NEAR, Edge.FAR).forEach { edge ->
            assertEquals(('h' downTo 'a').map(Char::toString), flipped.filter { it.edge == edge }.map { it.text })
        }
        listOf(Edge.LEFT, Edge.RIGHT).forEach { edge ->
            assertEquals((8 downTo 1).map(Int::toString), flipped.filter { it.edge == edge }.map { it.text })
        }
    }

    @Test fun perspectiveRimLabelsStayOutsideClickableCellsForBothOrientations() {
        for (flipped in listOf(false, true)) {
            val geometry = BoardGeometry().apply { this.flipped = flipped }
            val labels = BoardCoordinatesLayout.labels(geometry)
            labels.forEach { assertNull("${it.edge} ${it.text} must lie outside cells", geometry.cell(it.center.x, it.center.y)) }
            val left = labels.filter { it.edge == Edge.LEFT }
            assertTrue(left.first().center.x < left.last().center.x)
            assertTrue(left.zipWithNext().all { (a, b) -> a.center.y < b.center.y })
            val near = labels.filter { it.edge == Edge.NEAR }
            val far = labels.filter { it.edge == Edge.FAR }
            assertTrue(near.zipWithNext().all { (a, b) -> a.center.x < b.center.x })
            assertTrue(near.last().center.x - near.first().center.x > far.last().center.x - far.first().center.x)
        }
    }
}