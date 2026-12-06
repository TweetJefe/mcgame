package org.mobachess.screen

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Widget
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.BountyCoinAnimation
import org.mobachess.presentation.animation.OnlineGoldIncomeTimeline

/** Нижний слой Stack: начало полёта скрыто плашкой баланса. */
class GoldIncomeCoinView(private val assets: GameAssets, private val timeline: OnlineGoldIncomeTimeline) : Widget() {
    private val frames by lazy {
        val texture = assets.texture(BountyCoinAnimation.PATH)
        TextureRegion.split(texture,texture.width/4,texture.height/4).flatMap { it.toList() }
    }
    init { name = "online-gold-income-coin"; touchable = Touchable.disabled }
    override fun draw(batch: Batch, parentAlpha: Float) {
        if (timeline.active.isEmpty()) return
        val previous = batch.packedColor
        try {
            timeline.active.forEachIndexed { index, coin ->
                val pose = BountyCoinAnimation.pose(coin.age)
                val size = 58f
                batch.setColor(1f,1f,1f,pose.opacity*color.a*parentAlpha)
                batch.draw(frames[pose.frame],x+width/2-size/2+pose.drift-index*5f,
                    y+height*.35f-size/2+pose.rise,size,size)
            }
        } finally { batch.packedColor = previous }
    }
}
