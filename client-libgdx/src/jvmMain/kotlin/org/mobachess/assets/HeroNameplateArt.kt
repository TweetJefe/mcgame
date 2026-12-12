package org.mobachess.assets

import game.heroes.HeroType

/** Положение таблички на исходном PNG, до обрезки прозрачных краёв и приближения портрета. */
internal object HeroNameplateArt {
    const val PATH = "art/ui/heroes/nameplate.png"

    data class Plate(val x: Int, val y: Int, val width: Int, val height: Int, val tint: String = "E6BD9B")

    private val brass = Plate(420, 749, 184, 45)
    val plates = mapOf(
        HeroType.ARES to brass,
        HeroType.BOLOTNIK to Plate(420, 712, 184, 43, "D4B886"),
        HeroType.BOUNTY_CROW to Plate(403, 724, 218, 49, "E8B597"),
        HeroType.CHRONOMLIN to Plate(410, 749, 204, 45),
        HeroType.CLOWNGANGER to Plate(404, 749, 216, 45),
        HeroType.FAUN to brass.copy(tint = "D1CA99"),
        HeroType.GINSENG to brass.copy(tint = "E99A94"),
        HeroType.IZBA to brass,
        HeroType.KIKIMORA to Plate(420, 711, 184, 45, "C2D3B4"),
        HeroType.LESHY to Plate(410, 694, 204, 64, "D7AE89"),
        HeroType.LUMESHARD to Plate(423, 758, 216, 60, "E7C3BE"),
        HeroType.MOLEMINER to Plate(415, 749, 194, 45),
        HeroType.PHOENIX to brass,
        HeroType.PUDGE to Plate(390, 742, 246, 85, "A5C9DD"),
        HeroType.SHIVA to Plate(410, 760, 205, 62),
        HeroType.STRIX to Plate(428, 736, 169, 40, "D7AA84"),
        HeroType.SUN_WUKONG to Plate(401, 743, 224, 75, "B2D3F9"),
        HeroType.ZEUS to brass
    )
}
