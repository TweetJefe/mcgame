package org.mobachess

import org.junit.Assert.*
import org.junit.Test
import org.mobachess.presentation.FigureStatusLayout
import org.mobachess.presentation.animation.FigureStatusAnimation
import org.mobachess.presentation.animation.FigureStatusTimeline

class FigureStatusTest {
    @Test fun immunityFollowsTheServerFlagAndStopsWhenItIsRemoved() {
        val t=FigureStatusTimeline()
        val active=mapOf(7L to FigureStatusAnimation.active(false,false,false,true))
        t.update("match",active,0f)
        assertEquals(0f,t.age(7,FigureStatusAnimation.KINGS_IMMUNITY))
        t.update("match",active,.5f)
        assertEquals(.5f,t.age(7,FigureStatusAnimation.KINGS_IMMUNITY))
        t.update("match",mapOf(7L to FigureStatusAnimation.active(false,false,false)),.1f)
        assertNull(t.age(7,FigureStatusAnimation.KINGS_IMMUNITY))
        assertEquals("art/environments/env_animations/kings_immunity_aniamtion.png",FigureStatusAnimation.KINGS_IMMUNITY.assetPath)
    }
    @Test fun activeStatusesRemainReadableAfterTheirIntro() {
        for (frame in 0..2000) {
            val age=frame/40f
            for(status in FigureStatusAnimation.entries) {
                val sample=status.sample(age)
                assertTrue(sample.current in 0..15);assertTrue(sample.next in 0..15)
                assertTrue(sample.blend in 0f..1f)
                if(age>1f && status==FigureStatusAnimation.BLIND) {
                    assertTrue(sample.current in 3..8);assertTrue(sample.next in 3..8)
                }
                if(age>1f && status==FigureStatusAnimation.STUNNED) assertTrue(sample.current>=3)
            }
        }
    }
    @Test fun snapshotsDoNotRestartStatusesAndRemovalStopsThem() {
        val t=FigureStatusTimeline()
        val active=mapOf(1L to FigureStatusAnimation.active(true,true,true))
        t.update("match",active,.1f);assertEquals(0f,t.age(1,FigureStatusAnimation.STUNNED))
        t.update("match",active,.5f);assertEquals(.5f,t.age(1,FigureStatusAnimation.STUNNED))
        t.update("match",mapOf(1L to setOf(FigureStatusAnimation.BLIND)),.1f)
        assertNull(t.age(1,FigureStatusAnimation.STUNNED));assertEquals(.6f,t.age(1,FigureStatusAnimation.BLIND))
        t.update("match",active,.1f);assertEquals(0f,t.age(1,FigureStatusAnimation.STUNNED))
        t.update("different-match",active,.1f);assertEquals(0f,t.age(1,FigureStatusAnimation.BLIND))
        t.update("different-match",emptyMap(),.1f);assertNull(t.age(1,FigureStatusAnimation.BLIND))
    }
    @Test fun blindAndSilenceHaveSeparateFaceAnchorsForEveryHero() {
        val heroes=listOf("PUDGE","ARES","BABA_YAGA","BOLOTNIK","BOUNTY_CROW","CHRONOMLIN","CLOWNGANGER",
            "FAUN","GINSENG","IZBA","KIKIMORA","LESHY","LUMESHARD","MOLEMINER","PHOENIX","SHIVA","STRIX","SUN_WUKONG","SUPERNOVA","ZEUS",null)
        heroes.forEach { hero ->
            val layout=FigureStatusLayout.forModel(hero)
            assertTrue(layout.faceX in 0f..1f)
            assertTrue(layout.eyesY>layout.mouthY)
            assertTrue(layout.mouthY>0f && layout.eyesY<1f)
        }
    }
}
