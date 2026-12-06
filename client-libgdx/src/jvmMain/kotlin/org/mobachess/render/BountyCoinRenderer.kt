package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.BountyCoinAnimation
import org.mobachess.presentation.animation.OnlineBountyCoinTimeline

/** Рисуется перед фигурами: монета сначала скрыта за взявшей фигурой, затем взлетает. */
class BountyCoinRenderer(private val assets: GameAssets) {
    private val frames by lazy {
        val texture=assets.texture(BountyCoinAnimation.PATH)
        TextureRegion.split(texture,texture.width/BountyCoinAnimation.COLUMNS,texture.height/BountyCoinAnimation.ROWS).flatMap { it.toList() }
    }
    fun draw(batch: SpriteBatch,geometry: BoardGeometry,timeline: OnlineBountyCoinTimeline) {
        timeline.active.filter { it.started }.forEach { coin ->
            val anchor=geometry.anchor(Position(coin.origin.row,coin.origin.column))
            val pose=BountyCoinAnimation.pose(coin.age)
            val size=75f
            batch.setColor(1f,1f,1f,pose.opacity)
            batch.draw(frames[pose.frame],anchor.x+pose.drift-size/2,anchor.y-12f+pose.rise,size,size)
        }
        batch.color=Color.WHITE
    }
}

