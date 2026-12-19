package org.mobachess

import game.heroes.HeroType
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.assets.OnlineSkillIconCatalog
import org.mobachess.assets.SkillIconCatalog
import org.mobachess.presentation.help.HelpContext
import org.mobachess.presentation.help.HeroAbilityHelp

class HeroAbilityHelpTest {
    @Test fun heroesMenuResolvesEveryDraftIdentityWithoutDisplayNameMatching() {
        val catalog = org.mobachess.presentation.HeroCatalog()
        val menuGuide = org.mobachess.presentation.HeroGuide()
        catalog.draft.heroes().forEach { hero ->
            val entry = menuGuide.entry(hero)
            val canonical = requireNotNull(HeroAbilityHelp.guide(hero.name))
            assertEquals(canonical.heroName, entry.name)
            assertTrue("Missing overview for $hero", entry.paragraphs.any { canonical.overview in it })
            canonical.entries.filter { "online" in it.contexts }.forEach { ability ->
                assertTrue("Missing ability $hero / ${ability.title}",
                    entry.paragraphs.any { ability.description in it })
            }
        }
    }

    @Test fun heroesMenuUsesOnlineEbisuGuideAndDoesNotPresentLocalSwallow() {
        val entry = org.mobachess.presentation.HeroGuide().entry(HeroType.PUDGE)
        assertEquals("Эбису", entry.name)
        assertTrue(entry.paragraphs.any { "Богатый улов" in it })
        assertFalse(entry.paragraphs.any { "Проглотить" in it })
    }

    @Test fun samsaraUsesTheExistingRebirthIconAndSeparateOnlineGuide() {
        val online = HeroAbilityHelp.resolve("SHIVA", 1, "shiva.rebirth", HelpContext.ONLINE)!!
        val local = HeroAbilityHelp.resolve("SHIVA", 1, "shiva.rebirth", HelpContext.LOCAL)!!
        assertEquals("Сансара", online.title)
        assertEquals("Воскрешение", local.title)
        val art = org.mobachess.assets.OnlineSkillIconCatalog.forAbility("shiva.rebirth")!!
        assertEquals(online.title, art.title)
        assertNotNull(art.iconPath)
    }

    @Test fun everyCharacterAndFormHasGuide() {
        HeroAbilityHelp.expectedHeroes.forEach { id ->
            val guide = requireNotNull(HeroAbilityHelp.guide(id)) { "Missing hero guide: $id" }
            assertEquals(id, guide.heroId)
            assertTrue("Empty overview: $id", guide.overview.isNotBlank())
            assertTrue("Russian overview required: $id", guide.overview.any { it.code in 0x400..0x45f })
            assertFalse("Corrupted overview: $id", guide.overview.contains("???"))
        }
    }

    @Test fun everyRealLocalAndOnlineIconHasContextSpecificDescription() {
        HeroType.entries.forEach { hero ->
            SkillIconCatalog.slots(hero).forEachIndexed { index, slot ->
                val help = HeroAbilityHelp.resolve(hero.name, index, slot.ability?.id(), HelpContext.LOCAL)
                assertNotNull("Missing local $hero slot $index", help)
                assertEquals(hero.name, help!!.heroId)
                assertEquals(slot.passive, help.passive)
                assertTrue(help.description.isNotBlank())
            }
            OnlineSkillIconCatalog.slots(hero.name).forEach { slot ->
                val index = slot.slot
                val help = HeroAbilityHelp.resolve(hero.name, index, slot.abilityId, HelpContext.ONLINE)
                assertNotNull("Missing online $hero slot $index", help)
                assertEquals(hero.name, help!!.heroId)
                assertEquals(slot.abilityId == null, help.passive)
            }
        }
    }

    @Test fun copiedSkillsResolveOriginalOwnerAndUnknownIdsNeverShowUnrelatedSkill() {
        assertEquals("PUDGE", HeroAbilityHelp.resolve("GINSENG", 1, "HOOK", HelpContext.ONLINE)!!.heroId)
        assertEquals("GINSENG", HeroAbilityHelp.resolve("GINSENG", 1, "COPY_SPELL", HelpContext.ONLINE)!!.heroId)
        assertNull(HeroAbilityHelp.resolve("GINSENG", 1, "future.unknown", HelpContext.ONLINE))
    }

    @Test fun ebisuLocalSwallowAndOnlineLuckCannotShareWrongDescription() {
        val local = HeroAbilityHelp.resolve("PUDGE", 1, "SWALLOW", HelpContext.LOCAL)!!
        val online = HeroAbilityHelp.resolve("PUDGE", 1, "EBISU_LUCK", HelpContext.ONLINE)!!
        assertTrue("SWALLOW" in local.abilityIds)
        assertTrue("EBISU_LUCK" in online.abilityIds)
        assertNotEquals(local.description, online.description)
    }

    @Test fun metadataStaysReadableAndDoesNotInventActiveSkillsForForms() {
        listOf("ILLUSION", "EGG").forEach { id ->
            assertTrue("A form must not invent active abilities: $id", HeroAbilityHelp.guide(id)!!.entries.isEmpty())
        }
        val transform = HeroAbilityHelp.guide("BABA_YAGA")!!.entries.single()
        assertEquals(1, transform.slot)
        assertEquals(listOf("yaga.transform"), transform.abilityIds)
        assertEquals(listOf("online"), transform.contexts)
        HeroAbilityHelp.expectedHeroes.flatMap { HeroAbilityHelp.guide(it)!!.entries }.forEach { entry ->
            assertTrue(entry.slot in 0..1)
            assertTrue(entry.kind in setOf("active", "passive"))
            assertTrue(entry.contexts.all { it in setOf("local", "online") })
            assertTrue(entry.details.size <= 4)
            assertTrue("Missing title: ${entry.heroId}", entry.title.isNotBlank())
            assertEquals("Prices are excluded from the guide", "", entry.cost)
            val text = listOf(entry.title, entry.description, entry.cooldown).plus(entry.details).joinToString(" ")
            assertFalse(text.contains('\uFFFD'))
            assertFalse("Corrupted text: ${entry.heroId}", text.contains("???"))
            assertTrue("Russian description required: ${entry.heroId}", entry.description.any { it.code in 0x400..0x45f })
            assertFalse(text.contains("TODO"))
            val unsupported = text.filter { char -> char.code !in 32..126 && char.code !in 0x400..0x45f && char !in "→•—∞\n" }
            assertTrue("Unsupported font characters in ${entry.heroId}: $unsupported", unsupported.isEmpty())
        }
    }
}
