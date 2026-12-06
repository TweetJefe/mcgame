package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.OnlineMoveTimeline

/** Двигающаяся фигура рисуется поверх доски, как при переносе мышью. */
class OnlineMoveRenderer {
    fun draw(batch: SpriteBatch,geometry: BoardGeometry,state: ClientGameState,
             moves: OnlineMoveTimeline,pieces: OnlineAbilityRenderer,hidden: Set<Int>) {
        val active = moves.active
        active.flatMap { it.victims }.distinctBy { it.id }.filter { it.id !in hidden && state.pieces.none { current -> current.id == it.id } }.forEach {
            pieces.piece(batch,geometry,it,opacity=if(it.invisible) .55f else 1f)
        }
        active.filter { it.piece.id !in hidden }.forEach { playing ->
            val pose = playing.pose(geometry)
            pieces.piece(batch,geometry,playing.piece,anchor=pose.anchor,opacity=if(playing.piece.invisible) .55f else 1f,depth=pose.depth,ground=pose.ground,rotation=pose.rotation)
        }
    }
}
