package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.OnlineAbilityTimeline

class OnlineShivaDispelTest {
    private fun state(version: Long, events: String = "", debuffs: Boolean = true) = ClientGameState.decode(
        "dispel",version,JsonReader().parse("""{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":false,
        "pieces":[{"id":3,"side":"WHITE","body":"ROOK","hero_id":"SHIVA","position":{"row":3,"column":2}},
        {"id":4,"side":"WHITE","body":"PAWN","position":{"row":3,"column":4},"stunned":$debuffs,"blind_turns":${if(debuffs) 2 else 0}}],
        "events":[$events],"clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}"""))
    private val cast = """{"id":1,"kind":"ABILITY_USED","turn_number":1,"actor_id":3,"target_id":4,"ability_id":"shiva.lotus","from_position":{"row":3,"column":2},"to_position":{"row":3,"column":4}}"""

    @Test fun targetedDispelRemovesStatusIconsWithoutPlayingLotusCreation() {
        val before=state(1)
        val after=state(2,"""$cast,{"id":2,"kind":"MECHANIC_EFFECT","turn_number":1,"actor_id":3,"target_id":4,"effect_type":"shiva.dispelled","from_position":{"row":3,"column":2},"to_position":{"row":3,"column":4}}""",false)
        val timeline=OnlineAbilityTimeline(); timeline.accept(null,before); timeline.accept(before,after)
        assertEquals(listOf("shiva.dispelled"),timeline.terrainActive.map { it.ability })
        assertEquals(4,timeline.terrainActive.single().resultingSubjects.single().id)
        assertFalse(after.pieces[1].stunned); assertEquals(0,after.pieces[1].blindTurns)
        assertTrue(after.final.lotuses.isEmpty())
    }

    @Test fun oldLotusEventsStillHaveTheirOriginalAnimation() {
        val before=state(1); val after=state(2,cast)
        val timeline=OnlineAbilityTimeline(); timeline.accept(null,before); timeline.accept(before,after)
        assertTrue(timeline.terrainActive.any { it.ability=="shiva.lotus" })
    }
}
