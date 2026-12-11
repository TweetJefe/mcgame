package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.*
import org.mobachess.presentation.FigureStatusPlacement
import org.mobachess.presentation.animation.FigureStatusAnimation as Status

class UltimateReadyTest {
    @Test fun readinessUsesServerPriceAndPrivateResources() {
        val piece = OnlinePiece(1, OnlineSide.WHITE, "ROOK", OnlineSquare(2, 2),
            heroId="PUDGE", ultimateCharge=2, ultimateCost=2)
        assertTrue(piece.ultimateReady)
        assertFalse(piece.copy(ultimateCharge=1).ultimateReady)
        assertFalse(piece.copy(ultimateCost=3).ultimateReady)
        assertFalse(piece.copy(ultimateCost=0).ultimateReady)
        assertFalse(piece.copy(resourcesVisible=false).ultimateReady)
        assertFalse(piece.copy(isIllusion=true).ultimateReady)
    }

    @Test fun publicReadinessIsAuthoritativeWithoutRevealingPrivateCharges() {
        val piece = OnlinePiece(1, OnlineSide.BLACK, "ROOK", OnlineSquare(2, 2),
            heroId="PUDGE", ultimateCharge=0, ultimateCost=1, resourcesVisible=false,
            publicUltimateReady=true)
        assertTrue(piece.ultimateReady)
        assertFalse(piece.copy(publicUltimateReady=false).ultimateReady)
        assertFalse(piece.copy(isIllusion=true).ultimateReady)
        assertFalse(piece.copy(publicUltimateReady=null).ultimateReady)
        assertFalse(piece.copy(resourcesVisible=true, ultimateCharge=2, publicUltimateReady=false).ultimateReady)
    }

    @Test fun snapshotsExposeReadinessToEitherSideAndClearItAfterSpending() {
        for (viewer in OnlineSide.entries) for (ready in listOf(false, true, false)) {
            val enemy = OnlineSide.entries.single { it != viewer }
            val state = ClientGameState.decode("match", 1, JsonReader().parse("""
                {"phase":"ACTIVE","viewer_side":"$viewer","active_side":"$enemy",
                 "turn_number":1,"move_used":false,
                 "pieces":[{"id":1,"side":"$enemy","body":"ROOK","hero_id":"PUDGE",
                    "position":{"row":2,"column":2},"resources_visible":false,
                    "ultimate_cost":1,"ultimate_charge":0,"cooldown":0,"ultimate_ready":$ready}],
                 "clock":{"white_ns":100,"black_ns":100,"running_side":"$enemy"},
                 "outcome":{"finished":false,"winner":null,"reason":null}}
            """))
            val piece = state.pieces.single()
            assertEquals(ready, piece.ultimateReady)
            assertFalse(piece.resourcesVisible)
            assertEquals(0, piece.ultimateCharge)
            assertEquals(0, piece.cooldown)
        }
    }

    @Test fun torsoSlotAvoidsEveryOtherStatusForAllModelAnchors() {
        val heroes=listOf("PUDGE","ARES","BABA_YAGA","BOLOTNIK","BOUNTY_CROW","CHRONOMLIN",
            "CLOWNGANGER","FAUN","GINSENG","IZBA","KIKIMORA","LESHY","LUMESHARD",
            "MOLEMINER","PHOENIX","SHIVA","STRIX","SUN_WUKONG","SUPERNOVA","ZEUS")
        for (hero in heroes) for (scale in listOf(.6f,1f,1.3f)) for (mask in 0..15) {
            val active=(Status.entries.filter { it!=Status.ULTIMATE_READY }.filterIndexed { index, _ -> mask and (1 shl index)!=0 } + Status.ULTIMATE_READY).toSet()
            val slots=FigureStatusPlacement.slots(hero,0f,0f,80f*scale,100f*scale,scale,active)
            val ready=slots[Status.ULTIMATE_READY] ?: error("Missing readiness: $hero, $mask")
            assertEquals(40f*scale,ready.x,.001f)
            assertTrue(ready.size<=20f*scale)
            assertTrue(ready.y<=50f*scale)
            assertTrue(ready.y-ready.size/2>=2f*scale-.001f)
            slots.filterKeys { it!=Status.ULTIMATE_READY }.values.forEach {
                assertFalse("Overlapping $hero, $mask",ready.overlaps(it,1.9f*scale))
            }
        }
        val alone=FigureStatusPlacement.slots("PUDGE",0f,0f,80f,100f,1f,setOf(Status.ULTIMATE_READY))
        assertEquals(50f,alone.getValue(Status.ULTIMATE_READY).y,.001f)
        assertFalse(FigureStatusPlacement.slots("PUDGE",0f,0f,80f,100f,1f,
            setOf(Status.ULTIMATE_READY),face=false).containsKey(Status.ULTIMATE_READY))
    }
}
