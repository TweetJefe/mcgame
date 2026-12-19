package org.mobachess.assets

import game.heroes.HeroType

data class OnlineSkillArt(
    val slot: Int, val abilityId: String?, val iconPath: String?, val title: String,
    val requiresServerAbility: Boolean = false
)

/** Сетевые ID сопоставляются только с артом. Правила и доступность приходят с сервера. */
object OnlineSkillIconCatalog {
    private val ids = mapOf(
        "PUDGE" to listOf("HOOK", "EBISU_LUCK"), "LUMESHARD" to listOf("LASER", "TELEPORT"),
        "BOUNTY_CROW" to listOf("BOUNTY", "STEAL"), "ARES" to listOf("SPEAR", null),
        "ZEUS" to listOf("CHAIN_LIGHTNING", "THUNDERSTORM"), "CHRONOMLIN" to listOf("GRAPPLE", "EVOLVE"),
        "KIKIMORA" to listOf("YARN", "CLAY_POT"), "FAUN" to listOf("CLOUD", "INVISIBILITY"),
        "BOLOTNIK" to listOf("MUD", "AMBUSH"), "MOLEMINER" to listOf("PLANT_MINE", "DETONATE"),
        "IZBA" to listOf(null, "SUMMON_YAGA"), "LESHY" to listOf("leshy.vine", "leshy.forest"),
        "PHOENIX" to listOf(null, "phoenix.rebirth"), "SUPERNOVA" to listOf("supernova.pull", "supernova.shuffle"),
        "GINSENG" to listOf("DISPLACE", "COPY_SPELL"), "STRIX" to listOf("strix.rewind", "strix.timeSkip"),
        "SHIVA" to listOf("shiva.lotus", "shiva.rebirth"), "SUN_WUKONG" to listOf("sunwukong.shapeshift", "sunwukong.clone"),
        "CLOWNGANGER" to listOf("BOX", "ILLUSION")
    )
    private val art = ids.mapValues { (id, skills) ->
        val hero = HeroType.entries.first { it.name == id }
        SkillIconCatalog.slots(hero).mapIndexed { index, slot ->
            OnlineSkillArt(index, skills[index], slot.iconPath,
                when (skills[index]) {
                    "EBISU_LUCK" -> "Богатый улов"
                    "shiva.rebirth" -> "Сансара"
                    else -> slot.title
                })
        }
    } + ("KRAMPUS" to listOf(
        OnlineSkillArt(0, "krampus.fear", "art/heroes/krampus/krampus.png", "Панический страх"),
        OnlineSkillArt(1, "krampus.disobedience", "art/heroes/krampus/krampus.png", "Непослушание")
    )) + ("BABA_YAGA" to listOf(
        OnlineSkillArt(1, "yaga.transform", SkillIconCatalog.slots(HeroType.IZBA)[1].iconPath,
            "Превратиться в Избу", requiresServerAbility = true)
    ))
    fun canonical(id: String) = if (id == "SWALLOW") "EBISU_LUCK" else id
    fun slots(heroId: String?): List<OnlineSkillArt> = art[heroId].orEmpty()
    fun forAbility(id: String): OnlineSkillArt? = art.values.flatten().firstOrNull { it.abilityId == canonical(id) }
}
