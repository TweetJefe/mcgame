package org.mobachess.assets

import game.heroes.HeroType

/** Имена портретов независимы от моделей фигур и их временных форм. */
object HeroPortraitCatalog {
    val files = mapOf(
        HeroType.PUDGE to "ebisu", HeroType.LUMESHARD to "lumeshard",
        HeroType.BOUNTY_CROW to "bountycrow", HeroType.BOLOTNIK to "bolotnik",
        HeroType.IZBA to "izba", HeroType.BABA_YAGA to "babayaga",
        HeroType.GINSENG to "ginseng", HeroType.FAUN to "faun",
        HeroType.MOLEMINER to "moleminer", HeroType.ZEUS to "zeus",
        HeroType.CHRONOMLIN to "chronomlin", HeroType.KIKIMORA to "kikimora",
        HeroType.SUN_WUKONG to "wukong", HeroType.STRIX to "strix",
        HeroType.PHOENIX to "phoenix", HeroType.SUPERNOVA to "supernova",
        HeroType.LESHY to "leshy", HeroType.SHIVA to "shiva"
    ).mapValues { "art/portraits/runtime/${it.value}.png" } +
        (HeroType.KRAMPUS to "art/heroes/krampus/krampus.png")

    data class EyeFocus(val x: Float = .5f, val y: Float = .36f)
    private val eyes = mapOf(
        HeroType.BOUNTY_CROW to EyeFocus(.57f, .31f),
        HeroType.CHRONOMLIN to EyeFocus(.58f, .4f),
        HeroType.PUDGE to EyeFocus(.5f, .36f),
        HeroType.FAUN to EyeFocus(.55f, .32f),
        HeroType.GINSENG to EyeFocus(.54f, .34f),
        HeroType.IZBA to EyeFocus(.5f, .56f),
        HeroType.KIKIMORA to EyeFocus(.45f, .37f),
        HeroType.LESHY to EyeFocus(.48f, .34f),
        HeroType.LUMESHARD to EyeFocus(.51f, .34f),
        HeroType.MOLEMINER to EyeFocus(.49f, .35f),
        HeroType.PHOENIX to EyeFocus(.47f, .32f),
        HeroType.SHIVA to EyeFocus(.5f, .4f),
        HeroType.STRIX to EyeFocus(.57f, .35f),
        HeroType.SUN_WUKONG to EyeFocus(.53f, .44f),
        HeroType.ZEUS to EyeFocus(.5f, .38f)
    )
    fun eyeFocus(hero: HeroType): EyeFocus = eyes[hero] ?: EyeFocus()
}
