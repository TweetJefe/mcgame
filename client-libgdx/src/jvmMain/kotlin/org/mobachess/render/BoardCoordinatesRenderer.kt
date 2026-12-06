package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import org.mobachess.assets.GameAssets

/** Подписи доски одинаковы в локальном матче, песочнице и сетевой игре. */
class BoardCoordinatesRenderer(private val assets: GameAssets) {
    private val cream = Color.valueOf("F4D9A0")
    fun draw(batch: SpriteBatch, geometry: BoardGeometry) {
        val previous = Color(assets.small.color)
        try {
            assets.small.color = cream
            for(rank in 0..7) {
                val p = geometry.point(-.35f,rank+.5f)
                assets.small.draw(batch,if(geometry.flipped) "${8-rank}" else "${rank+1}",p.x,p.y)
            }
            for(file in 0..7) {
                val p = geometry.point(file+.48f,-.30f)
                assets.small.draw(batch,('a'+if(geometry.flipped) 7-file else file).toString(),p.x,p.y)
            }
        } finally { assets.small.color = previous }
    }
}
