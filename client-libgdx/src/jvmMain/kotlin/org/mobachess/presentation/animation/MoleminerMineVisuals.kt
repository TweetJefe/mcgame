package org.mobachess.presentation.animation

import game.heroes.moleminer.MoleminerAbility
import game.history.GameEvent
import game.state.GameSnapshot

object MoleminerMineArt {
    const val PLANT_PATH = "art/animations/moleminer/moleminer_skill_sprite.png"
    const val BOMB_PATH = "art/heroes/moleminer/bomb.png"
    const val PLANT_DURATION = 1.4f
}

class MinePlantEffectFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? {
        if (!event.isAbility(MoleminerAbility.PLANT_MINE)) return null
        val square = event.from() ?: return null
        return SpriteEffect(square, MoleminerMineArt.PLANT_DURATION, size = 96f, heightOffset = 46f,
            blendFrames = true, subjectId = event.actorId())
    }
}

class MineDetonationEffectFactory : SpriteEffectFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): SpriteEffect? {
        if (event.legacyKind() != GameEvent.Kind.MINE_TRIGGER) return null
        val square = event.to() ?: return null
        return SpriteEffect(square, MoleminerUltimateArt.EXPLOSION, size = 150f, heightOffset = 69f,
            blendFrames = true, fadeOutSeconds = .2f)
    }
}
