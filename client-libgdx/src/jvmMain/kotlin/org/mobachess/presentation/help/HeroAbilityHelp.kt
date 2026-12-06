package org.mobachess.presentation.help

import com.badlogic.gdx.utils.JsonReader
import game.heroes.HeroType
import org.mobachess.assets.OnlineSkillIconCatalog
import java.io.InputStreamReader

enum class HelpContext(val id: String) { ONLINE("online"), LOCAL("local") }

data class AbilityHelp(
    val heroId: String, val heroName: String, val slot: Int,
    val abilityIds: List<String>, val contexts: List<String>,
    val title: String, val kind: String, val description: String,
    val details: List<String>, val cooldown: String, val cost: String,
) {
    val passive: Boolean get() = kind == "passive"
}

data class HeroGuide(val heroId: String, val heroName: String, val overview: String, val entries: List<AbilityHelp>)

/** Публичная справка: она не вычисляет доступность и не читает скрытые ресурсы соперника. */
object HeroAbilityHelp {
    val expectedHeroes: Set<String> = HeroType.entries.filter { it != HeroType.NONE }.map { it.name }.toSet() + "EGG"
    private val guides: Map<String, HeroGuide> by lazy {
        expectedHeroes.mapNotNull { id -> read(id)?.let { id to it } }.toMap()
    }

    fun guide(heroId: String?): HeroGuide? = heroId?.let { guides[it] }

    fun resolve(heroId: String?, slot: Int, abilityId: String?, context: HelpContext): AbilityHelp? {
        val id = abilityId?.let { if (context == HelpContext.ONLINE) OnlineSkillIconCatalog.canonical(it) else it }
        if (id != null) {
            guides.values.asSequence().flatMap { it.entries.asSequence() }.firstOrNull {
                context.id in it.contexts && id in it.abilityIds
            }?.let { return it }
            return null
        }
        return guide(heroId)?.entries?.firstOrNull { it.slot == slot && context.id in it.contexts }
    }

    private fun read(id: String): HeroGuide? {
        val stream = javaClass.classLoader.getResourceAsStream("help/heroes/$id.json") ?: return null
        val data = InputStreamReader(stream, Charsets.UTF_8).use { JsonReader().parse(it) }
        require(data.getString("heroId") == id) { "Hero guide identity differs from resource name" }
        val name = data.getString("heroName")
        val entries = data.get("entries").map { entry ->
            AbilityHelp(id, name, entry.getInt("slot"),
                entry.get("abilityIds").map { it.asString() }, entry.get("contexts").map { it.asString() },
                entry.getString("title"), entry.getString("kind"), entry.getString("description"),
                entry.get("details").map { it.asString() }, entry.getString("cooldown"), entry.getString("cost"))
        }
        return HeroGuide(id, name, data.getString("overview"), entries)
    }
}
