package org.mobachess.presentation

import game.heroes.HeroType
import org.mobachess.presentation.help.HelpContext
import org.mobachess.presentation.help.HeroAbilityHelp

data class HeroGuideEntry(val name: String, val paragraphs: List<String>)

/** Меню и матч используют одну справку с явным игровым контекстом. */
class HeroGuide {
    fun entry(hero: HeroType, context: HelpContext = HelpContext.ONLINE): HeroGuideEntry =
        entry(hero.name, context)

    fun entry(heroId: String, context: HelpContext = HelpContext.ONLINE): HeroGuideEntry {
        val guide = HeroAbilityHelp.guide(heroId)
            ?: return HeroGuideEntry(heroId, listOf("Описание пока не добавлено."))
        val paragraphs = mutableListOf("О герое — ${guide.overview}")
        guide.entries.filter { context.id in it.contexts }.forEach { ability ->
            val category = when {
                ability.passive && ability.slot == 1 -> "Пассивный ультимейт"
                ability.passive -> "Пассивная способность"
                ability.slot == 1 -> "Ультимейт"
                else -> "Навык"
            }
            val detail = buildString {
                append(ability.description)
                ability.details.forEach { append("\n\n").append(it) }
                if (ability.cost.isNotBlank()) append("\n\nСтоимость: ").append(ability.cost)
                if (ability.cooldown.isNotBlank()) append("\n\nПерезарядка: ").append(ability.cooldown)
            }
            paragraphs.add("$category: ${ability.title} — $detail")
        }
        return HeroGuideEntry(guide.heroName, paragraphs.toList())
    }
}
