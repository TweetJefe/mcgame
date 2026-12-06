package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import model.Position
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import org.mobachess.presentation.animation.WukongCloudEffectFactory
import org.mobachess.render.BoardEffectLayout
import org.mobachess.render.BoardGeometry
import org.mobachess.render.ClownSplitRenderer
import org.mobachess.render.Point

class HeroAnimationAlignmentTest {
    private fun assertPoint(expected: Point, actual: Point) {
        assertEquals(expected.x, actual.x, .001f)
        assertEquals(expected.y, actual.y, .001f)
    }

    @Test fun cloudsStayAroundTheFeetAndShrinkTowardsTheFarRankInBothOrientations() {
        for (flipped in listOf(false, true)) {
            val geometry = BoardGeometry().apply { this.flipped = flipped }
            val near = Position(if (flipped) 7 else 0, 3)
            val far = Position(if (flipped) 0 else 7, 3)
            fun cloud(square: Position) = BoardEffectLayout.stationary(geometry, square,
                WukongCloudEffectFactory.SIZE, WukongCloudEffectFactory.HEIGHT_OFFSET)
            for (square in listOf(near, far)) {
                val bounds = cloud(square)
                val feet = geometry.anchor(square)
                assertEquals(feet.x, bounds.bottom.x, .001f)
                assertTrue("Cloud must extend below the feet", bounds.bottom.y < feet.y)
                assertTrue("Cloud must cover the model", bounds.bottom.y + bounds.size > feet.y + 100f * BoardEffectLayout.depth(geometry, square))
            }
            assertTrue(cloud(far).size < cloud(near).size)
        }
    }

    @Test fun splitBodiesStartTogetherAndLandExactlyOnTheirOwnAuthoritativeSquares() {
        val origin = Position(3, 3)
        val destinations = listOf(Position(0, 7), Position(7, 0))
        val renderer = ClownSplitRenderer()
        for (flipped in listOf(false, true)) {
            val geometry = BoardGeometry().apply { this.flipped = flipped }
            for (destination in destinations) {
                val initial = renderer.pose(origin, destination, 0f, geometry)
                val final = renderer.pose(origin, destination, ClownSplitRenderer.DURATION, geometry)
                assertPoint(geometry.anchor(origin), initial.anchor)
                assertPoint(geometry.anchor(destination), final.anchor)
                assertPoint(final.anchor, final.ground)
                assertEquals(BoardEffectLayout.depth(geometry, destination), final.depth, .001f)
            }
        }
    }

    @Test fun serverSplitKeepsBothNewModelsAndNeverChangesTheirRealPositionsDuringAnimation() {
        fun piece(id: Int, row: Int, column: Int) = """{"id":$id,"side":"WHITE","body":"KNIGHT","hero_id":"CLOWNGANGER","position":{"row":$row,"column":$column}}"""
        fun state(version: Long, pieces: String, events: String = "") = ClientGameState.decode("split", version,
            JsonReader().parse("""{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":false,
            "pieces":[$pieces],"events":[$events],"clock":{"white_ns":99,"black_ns":99},"outcome":{"finished":false}}"""))
        val before = state(1, piece(3,3,3))
        val after = state(2, piece(3,5,4) + "," + piece(4,4,4), """{"id":1,"kind":"ABILITY_USED","turn_number":1,
            "actor_id":3,"target_id":4,"ability_id":"ILLUSION","from_position":{"row":3,"column":3},"to_position":{"row":4,"column":4}}""")
        val timeline = OnlineAbilityTimeline()
        timeline.accept(null,before)
        timeline.accept(before,after)
        assertEquals(setOf(3,4), timeline.terrainActive.single().resultingSubjects.map { it.id }.toSet())
        val confirmed = after.pieces.map { it.position }
        timeline.update(.4f)
        assertEquals(confirmed,after.pieces.map { it.position })
        timeline.update(.5f)
        assertFalse(timeline.busy)
        assertEquals(confirmed,after.pieces.map { it.position })
    }
}
