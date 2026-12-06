package org.mobachess.presentation

/** Координаты лица относительно обрезанного спрайта: x слева направо, y снизу вверх. */
data class FigureStatusLayout(val faceX: Float = .5f, val eyesY: Float = .78f, val mouthY: Float = .65f) {
    companion object {
        private val heroes = mapOf(
            "PUDGE" to FigureStatusLayout(.52f,.76f,.63f),
            "ARES" to FigureStatusLayout(.58f,.78f,.66f),
            "BABA_YAGA" to FigureStatusLayout(.41f,.76f,.64f),
            "BOLOTNIK" to FigureStatusLayout(.51f,.69f,.57f),
            "BOUNTY_CROW" to FigureStatusLayout(.57f,.74f,.62f),
            "CHRONOMLIN" to FigureStatusLayout(.60f,.76f,.64f),
            "CLOWNGANGER" to FigureStatusLayout(.50f,.73f,.61f),
            "FAUN" to FigureStatusLayout(.65f,.80f,.68f),
            "GINSENG" to FigureStatusLayout(.51f,.70f,.58f),
            "IZBA" to FigureStatusLayout(.47f,.60f,.47f),
            "KIKIMORA" to FigureStatusLayout(.48f,.74f,.62f),
            "LESHY" to FigureStatusLayout(.43f,.67f,.55f),
            "LUMESHARD" to FigureStatusLayout(.44f,.72f,.60f),
            "MOLEMINER" to FigureStatusLayout(.44f,.73f,.61f),
            "PHOENIX" to FigureStatusLayout(.47f,.73f,.61f),
            "SHIVA" to FigureStatusLayout(.42f,.74f,.62f),
            "STRIX" to FigureStatusLayout(.45f,.73f,.61f),
            "SUN_WUKONG" to FigureStatusLayout(.49f,.65f,.53f),
            "SUPERNOVA" to FigureStatusLayout(.51f,.69f,.57f),
            "ZEUS" to FigureStatusLayout(.56f,.71f,.59f)
        )
        fun forModel(heroId: String?) = heroes[heroId] ?: FigureStatusLayout()
    }
}
