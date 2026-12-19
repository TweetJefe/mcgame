package org.mobachess.assets

import game.heroes.HeroType
import model.FigureColor

/** Привязка моделей к личности и стороне фигуры; каталог героев использует исходный рисунок. */
object HeroArtCatalog {
    data class SpriteFrame(val left: Int, val top: Int, val width: Int, val height: Int, val anchorX: Float)
    data class Key(val hero: HeroType, val side: FigureColor)

    val files = mapOf(
        HeroType.PUDGE to "pudge/ebisu.png", HeroType.LUMESHARD to "lumeshard/lumeshard.png",
        HeroType.BOUNTY_CROW to "bounty_crow/bountycrow.png", HeroType.BOLOTNIK to "bolotnik/Bolotnik.png",
        HeroType.IZBA to "izba/izba.png", HeroType.BABA_YAGA to "baba_yaga/baba yaga.png",
        HeroType.GINSENG to "ginseng/ginseng.png", HeroType.FAUN to "faun/faun.png",
        HeroType.ARES to "ares/ares.png", HeroType.CLOWNGANGER to "clownganger/clownganger.png",
        HeroType.ILLUSION to "clownganger/clownganger - ultimate.png", HeroType.MOLEMINER to "moleminer/moleminer.png",
        HeroType.ZEUS to "zeus/zeus.png", HeroType.CHRONOMLIN to "chronomlin/chronomlin.png",
        HeroType.KIKIMORA to "kikimora/kikimora.png", HeroType.SUN_WUKONG to "sun_wukong/wukong.png",
        HeroType.STRIX to "strix/strix.png", HeroType.PHOENIX to "phoenix/phoenix.png",
        HeroType.LESHY to "leshy/leshy.png", HeroType.SHIVA to "shiva/shiva.png",
        HeroType.KRAMPUS to "krampus/krampus.png",
        HeroType.SUPERNOVA to "supernova/Supernova.png"
    ).mapValues { "art/heroes/${it.value}" }

    val sideFiles = buildMap {
        files.forEach { (hero, path) ->
            for (side in listOf(FigureColor.WHITE, FigureColor.BLACK)) {
                put(Key(hero, side), "${path.removeSuffix(".png")}_${side.name.lowercase()}.png")
            }
        }
    }
    val paths: List<String> = (files.values + sideFiles.values).distinct()

    // У Хрономлина центр подставки смещён относительно силуэта из-за выступающего гарпуна.
    // У новых рисунков собственные рамки: их разрешение отличается от исходной модели.
    val framing = mapOf(
        "art/heroes/chronomlin/chronomlin.png" to SpriteFrame(77, 109, 780, 698, .56f),
        "art/heroes/chronomlin/chronomlin_white.png" to SpriteFrame(93, 130, 948, 868, (627f - 93f) / 948f),
        "art/heroes/chronomlin/chronomlin_black.png" to SpriteFrame(94, 129, 955, 869, (627f - 94f) / 955f)
    )

    fun pathFor(hero: HeroType, side: FigureColor): String? = sideFiles[Key(hero, side)]
}
