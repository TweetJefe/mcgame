package org.mobachess.assets

import game.heroes.HeroType

/** Только оформление готовности ульты; игровые условия остаются в снимке партии. */
data class UltimateReadySmokeStyle(
    val path: String,
    val framesPerSecond: Float = 8f,
    val opacity: Float = .90f,
    val widthRatio: Float = 1.25f,
    val heightRatio: Float = .42f,
    val baseRatio: Float = -.06f,
    val red: Float = 1f,
    val green: Float = 1f,
    val blue: Float = 1f,
    val monochrome: Boolean = true
)

object UltimateReadySmokeCatalog {
    private const val SMOKE_PATH = "art/animations/ultimate_ready_smoke/ginseng.png"

    // Узнаваемый основной цвет героя: не средний цвет пикселей и не палитра вспышки каста.
    private val smokeColors = mapOf(
        HeroType.PUDGE to "19D7C8",
        HeroType.LUMESHARD to "13BAFF",
        HeroType.BOUNTY_CROW to "24D273",
        HeroType.BOLOTNIK to "8CBF21",
        HeroType.IZBA to "73B52C",
        HeroType.BABA_YAGA to "92C73E",
        HeroType.FAUN to "AB55F3",
        HeroType.ARES to "FF3826",
        HeroType.CLOWNGANGER to "A74BFF",
        HeroType.MOLEMINER to "FF9A20",
        HeroType.ZEUS to "42D7FF",
        HeroType.CHRONOMLIN to "24DDD9",
        HeroType.KIKIMORA to "30E5C6",
        HeroType.SUN_WUKONG to "FFBD12",
        HeroType.STRIX to "16E0B8",
        HeroType.PHOENIX to "FF7900",
        HeroType.SUPERNOVA to "9750FF",
        HeroType.LESHY to "63D52F",
        HeroType.KRAMPUS to "B8397C",
        HeroType.SHIVA to "29B6FF"
    )

    private val styles = smokeColors.entries.associate { (hero, color) ->
        val rgb = color.toInt(16)
        hero.name to UltimateReadySmokeStyle(
            SMOKE_PATH,
            red = ((rgb shr 16) and 255) / 255f,
            green = ((rgb shr 8) and 255) / 255f,
            blue = (rgb and 255) / 255f
        )
    } + (HeroType.GINSENG.name to UltimateReadySmokeStyle(
        SMOKE_PATH, red = .95f, green = .65f, blue = .62f, monochrome = false
    ))

    val paths: List<String> = styles.values.map { it.path }.distinct()
    fun forModel(heroId: String?): UltimateReadySmokeStyle? = styles[heroId]
}
