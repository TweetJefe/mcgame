package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.assets.ItemIconCatalog
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.EbisuLuckAnimation
import org.mobachess.presentation.animation.OnlineAbilityTimeline

class EbisuLuckTest {
    private val icons = ItemIconCatalog.files.keys.toList()
    private fun state(version: Long, events: String = "") = ClientGameState.decode("luck", version, JsonReader().parse("""
        {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":false,
         "pieces":[{"id":2,"side":"WHITE","body":"ROOK","hero_id":"PUDGE","position":{"row":3,"column":3}}],
         "events":[$events],"economy":{},"clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}
    """))
    private val cast = """{"id":1,"kind":"ABILITY_USED","actor_id":2,"ability_id":"EBISU_LUCK","turn_number":1,"move_used":false,"from_position":{"row":3,"column":3}}"""
    private val effect = """{"id":2,"kind":"MECHANIC_EFFECT","actor_id":2,"turn_number":1,"move_used":false,"effect_type":"ebisu.luck",
        "from_position":{"row":3,"column":3},"to_position":{"row":3,"column":3},
        "effect_attributes":{"item":"WITHERED_BRANCH","reel_0":"WITHERED_BRANCH","reel_1":"WITHERED_BRANCH","reel_2":"WITHERED_BRANCH"}}"""

    @Test fun sixIconsStopOnServerResultWithStaggeredReels() {
        assertEquals(6, icons.size)
        icons.forEach { result ->
            for (column in 0..2) {
                for (tick in 0..320) {
                    val frame = EbisuLuckAnimation.reel(tick / 100f, column, icons, result)
                    assertTrue(frame.first in icons)
                    assertTrue(frame.second == null || frame.second in icons)
                    assertTrue(frame.offset >= 0f && frame.offset < 1f)
                }
                val final = EbisuLuckAnimation.reel(EbisuLuckAnimation.lastStop, column, icons, result)
                assertEquals(result, final.first)
                assertNull(final.second)
                assertEquals(0f, final.offset)
            }
        }
        assertNull(EbisuLuckAnimation.reel(1.7f, 0, icons, icons[0]).second)
        assertNotNull(EbisuLuckAnimation.reel(1.7f, 2, icons, icons[0]).second)
    }

    @Test fun winAndEmptyOutcomeKeepTheirServerReels() {
        listOf(List(3) { icons[0] }, icons.take(3)).forEach { results ->
            val stopped = results.mapIndexed { column, result ->
                EbisuLuckAnimation.reel(3f, column, icons, result).first
            }
            assertEquals(results, stopped)
        }
    }

    @Test fun castAndResultProduceOneAnimationAndDuplicatesDoNotReplay() {
        val before = state(1)
        val after = state(2, "$cast,$effect")
        val timeline = OnlineAbilityTimeline()
        timeline.accept(null, before); timeline.accept(before, after)
        assertEquals(1, timeline.startedCount)
        assertEquals("EBISU_LUCK", timeline.active.single().ability)
        assertEquals("WITHERED_BRANCH", timeline.active.single().event.effectAttributes["item"])
        assertFalse(timeline.active.single().animatedPiece)
        timeline.accept(after, after); assertEquals(1, timeline.startedCount)
        timeline.update(EbisuLuckAnimation.DURATION); assertTrue(timeline.active.isEmpty())
        timeline.reset(); timeline.accept(after, state(3, "$cast,$effect"))
        assertTrue(timeline.active.isEmpty()); assertEquals(1, timeline.startedCount)
    }
}

