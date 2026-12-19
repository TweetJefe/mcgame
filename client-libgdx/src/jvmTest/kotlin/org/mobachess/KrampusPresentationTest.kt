package org.mobachess

import game.heroes.HeroType
import model.FigureColor
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.assets.*
import org.mobachess.presentation.help.*

class KrampusPresentationTest {
    @Test fun serverSkillsHaveIndependentSelectableSlotsAndHelp() {
        val slots = OnlineSkillIconCatalog.slots("KRAMPUS")
        assertEquals(listOf(0, 1), slots.map { it.slot })
        assertEquals(listOf("krampus.fear", "krampus.disobedience"), slots.map { it.abilityId })
        slots.forEach {
            assertNotNull(it.iconPath)
            assertNotNull(HeroAbilityHelp.resolve("KRAMPUS", it.slot, it.abilityId, HelpContext.ONLINE))
        }
        assertTrue(SkillIconCatalog.slots(HeroType.KRAMPUS).isEmpty())
        assertFalse(HeroType.localValues().contains(HeroType.KRAMPUS))
        val catalog = org.mobachess.presentation.HeroCatalog()
        assertFalse(catalog.draft.heroes().contains(HeroType.KRAMPUS))
        assertEquals(1, catalog.galleryHeroes(game.draft.DraftRole.KNIGHT).count { it == HeroType.KRAMPUS })
    }

    @Test fun bothSidesUseDistinctExistingModels() {
        val white = HeroArtCatalog.pathFor(HeroType.KRAMPUS, FigureColor.WHITE)!!
        val black = HeroArtCatalog.pathFor(HeroType.KRAMPUS, FigureColor.BLACK)!!
        assertNotEquals(white, black)
        listOf(white, black).forEach { assertTrue(java.io.File(it).isFile || java.io.File("../$it").isFile) }
        assertEquals("Крампус", HeroAbilityHelp.guide("KRAMPUS")!!.heroName)
    }
}
