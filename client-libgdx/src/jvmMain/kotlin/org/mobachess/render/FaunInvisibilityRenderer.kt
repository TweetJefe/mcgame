package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import game.state.GameSnapshot
import game.state.PieceState
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.FaunInvisibilityEffectFactory
import org.mobachess.presentation.animation.FaunInvisibilityVisuals

/** Облако и прозрачность модели используют одну шкалу времени. */
class FaunInvisibilityRenderer(assets: GameAssets) {
    private val cloud = StationarySpriteEffectRenderer(assets, FaunInvisibilityVisuals.PATH, FaunInvisibilityEffectFactory())

    fun update(session: Any, state: GameSnapshot, delta: Float) = cloud.update(session, state, delta)
    fun opacity(state: GameSnapshot, piece: PieceState): Float =
        FaunInvisibilityVisuals.opacity(state, piece, cloud.effects())
    fun draw(batch: SpriteBatch, geometry: BoardGeometry) = cloud.draw(batch, geometry)
    fun dispose() = cloud.dispose()
}
