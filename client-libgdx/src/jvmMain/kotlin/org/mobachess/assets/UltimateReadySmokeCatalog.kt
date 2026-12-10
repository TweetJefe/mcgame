package org.mobachess.assets

import game.heroes.HeroType
import org.mobachess.presentation.HeroVisuals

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

    // Постоянный дым подбирается по основной модельке, а не по цвету вспышки каста.
    private val smokeColors = mapOf(
        HeroType.PUDGE to "42CCD2",
        HeroType.CHRONOMLIN to "C99154",
        HeroType.BOUNTY_CROW to "3D8FA6",
        HeroType.IZBA to "8C9564",
        HeroType.SUPERNOVA to "9E78E8"
    )

    // У всех героев единая фактура; палитра берётся из общего оформления клиента.
    private val styles = HeroType.entries.filter { it != HeroType.NONE && it != HeroType.ILLUSION }
        .associate { hero ->
            val rgb = (smokeColors[hero] ?: HeroVisuals.castColor(hero)).toInt(16)
            hero.name to UltimateReadySmokeStyle(SMOKE_PATH,
                red = ((rgb shr 16) and 255) / 255f,
                green = ((rgb shr 8) and 255) / 255f,
                blue = (rgb and 255) / 255f)
        } + mapOf(
            "GINSENG" to UltimateReadySmokeStyle(SMOKE_PATH,
                red = .95f, green = .65f, blue = .62f, monochrome = false)
        )
    val paths: List<String> = styles.values.map { it.path }.distinct()
    fun forModel(heroId: String?): UltimateReadySmokeStyle? = styles[heroId]
}
