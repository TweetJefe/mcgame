package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.GinsengRootAnimation
import org.mobachess.presentation.animation.PiecePose

/** Overlay follows the current figure pose, including drag and confirmed movement. */
class GinsengRootRenderer(private val assets: GameAssets) {
    private val frames by lazy {
        val texture = assets.texture(GinsengRootAnimation.PATH)
        require(texture.width % 4 == 0 && texture.height % 4 == 0)
        TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }
    }
    private val blender = SpriteFrameBlender()
    var visibility: (Int) -> Float = { 1f }

    fun draw(batch: SpriteBatch, geometry: BoardGeometry, state: ClientGameState,
             animation: GinsengRootAnimation, pose: (Int) -> PiecePose?) {
        val saved = batch.packedColor
        try {
            animation.active.forEach { effect ->
                val piece = state.pieces.firstOrNull { it.id == effect.pieceId } ?: return@forEach
                val opacity = visibility(piece.id) * if (piece.invisible) .55f else 1f
                if (opacity <= 0f) return@forEach
                val current = pose(piece.id)
                val depth = current?.depth ?: BoardFigureLayout.depth(geometry.display(Position(piece.position.row,piece.position.column)).row.toFloat())
                val anchor = current?.anchor ?: geometry.anchor(Position(piece.position.row,piece.position.column))
                val size = 100f * depth
                val frame = (effect.age / GinsengRootAnimation.DURATION).coerceIn(0f,1f) * 15f
                val index = frame.toInt().coerceIn(0,15)
                val alpha = minOf(effect.age/.08f, (GinsengRootAnimation.DURATION-effect.age)/.18f, 1f).coerceIn(0f,1f)
                batch.setColor(1f,1f,1f,opacity*alpha)
                blender.draw(batch,frames[index],frames[(index+1).coerceAtMost(15)],frame-index) {
                    batch.draw(frames[index],anchor.x-size/2f,anchor.y+42f*depth-size/2f,size,size)
                }
            }
        } finally { batch.setPackedColor(saved) }
    }

    fun dispose() { blender.dispose() }
}
