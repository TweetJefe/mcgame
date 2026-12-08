package org.mobachess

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
