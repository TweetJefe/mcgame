package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.GinsengRootAnimation

class GinsengRootAnimationTest {
    private val use = """{"id":1,"kind":"MECHANIC_EFFECT","turn_number":1,"actor_id":3,"effect_type":"items.ginseng_root_used","from_position":{"row":3,"column":3},"to_position":{"row":3,"column":3}}"""
    private fun state(version: Long, events: String = "", visible: Boolean = true, viewer: String = "WHITE") =
        ClientGameState.decode("root",version,JsonReader().parse("""{"phase":"ACTIVE","viewer_side":"$viewer","active_side":"WHITE","turn_number":1,"move_used":false,
        "pieces":[${if(visible) """{"id":3,"side":"WHITE","body":"ROOK","position":{"row":3,"column":3}}""" else ""}],
        "events":[$events],"clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}"""))

    @Test fun onlyConfirmedConsumptionStartsOneEffectForEitherViewer() {
        for (viewer in listOf("WHITE","BLACK")) {
            val before=state(1,viewer=viewer); val after=state(2,use,viewer=viewer)
            val animation=GinsengRootAnimation();animation.accept(null,before)
            assertTrue(animation.active.isEmpty())
            animation.accept(before,after);assertEquals(3,animation.active.single().pieceId)
            animation.update(.3f)
            animation.accept(after,after);animation.accept(after,state(3,use,viewer=viewer))
            assertEquals(1,animation.active.size);assertEquals(.3f,animation.active.single().age,0f)
            animation.update(2f);assertTrue(animation.active.isEmpty())
        }
    }

    @Test fun failedUseAndReconnectHistoryNeverReplayTheAnimation() {
        val before=state(1);val after=state(2,use)
        val animation=GinsengRootAnimation();animation.accept(null,before)
        animation.accept(before,state(2));assertTrue(animation.active.isEmpty())
        animation.reset();animation.accept(null,after);assertTrue(animation.active.isEmpty())
        animation.accept(after,state(3,use));assertTrue(animation.active.isEmpty())
    }

    @Test fun invisibleOrRemovedActorsAreNotReconstructedFromEventCoordinates() {
        val before=state(1);val after=state(2,use)
        val animation=GinsengRootAnimation();animation.accept(null,before);animation.accept(before,after)
        animation.accept(after,state(3,use,visible=false));assertTrue(animation.active.isEmpty())
        val hidden=GinsengRootAnimation();hidden.accept(null,state(1,visible=false))
        hidden.accept(null,state(2,use,visible=false));assertTrue(hidden.active.isEmpty())
    }
}
