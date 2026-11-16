package org.mobachess.presentation.animation

import game.history.GameEvent
import game.state.GameSnapshot

/** Движение исполнителя начинается только после попадания гарпуна. */
class ChronomlinGrappleAnimationFactory : AbilityAnimationFactory {
    override fun create(event: GameEvent, before: GameSnapshot, after: GameSnapshot): PieceAnimation? =
        ChronomlinGrapplePlan.create(event, before, after)?.let(::ChronomlinGrappleAnimation)
}
