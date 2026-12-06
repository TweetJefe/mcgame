package org.mobachess.screen

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Widget
import org.mobachess.assets.GameAssets
import org.mobachess.assets.HudDigitsArt

/** Баланс в половинках золота рисуется исходными цифрами, включая дробную часть. */
class GoldBalanceView(private val assets: GameAssets) : Widget() {
    private val glyphs by lazy {
        val texture = assets.texture(HudDigitsArt.PATH)
        HudDigitsArt.glyphs.map { TextureRegion(texture,it.x,HudDigitsArt.TOP,it.width,HudDigitsArt.HEIGHT) }
    }
    private var text = "0"
    init { name = "online-gold-balance"; touchable = Touchable.disabled }
    fun setHalves(value: Int) { require(value >= 0); text = formatGold(value) }
    override fun draw(batch: Batch, parentAlpha: Float) {
        val desiredHeight = minOf(28f,height*.5f)
        fun units(char: Char) = if (char == ',') .20f else HudDigitsArt.glyphs[char-'0'].width.toFloat()/HudDigitsArt.HEIGHT
        val units = text.sumOf { units(it).toDouble() }.toFloat() + (text.length-1)*.07f
        val digitHeight = minOf(desiredHeight,(width-24f).coerceAtLeast(1f)/units)
        val total = units * digitHeight
        var left = x + (width-total)/2
        val bottom = y + (height-digitHeight)/2
        val previous = batch.packedColor
        try {
            batch.setColor(1f,1f,1f,color.a*parentAlpha)
            text.forEach { char ->
                val w = units(char)*digitHeight
                if (char == ',') {
                    // У листа нет запятой: небольшой пиксельный знак в цвете нижней кромки цифр.
                    val alpha = color.a*parentAlpha
                    batch.setColor(.22f,.13f,.08f,alpha)
                    batch.draw(assets.pixel,left,bottom-1f,w,6f*digitHeight/28f)
                    batch.setColor(.96f,.80f,.53f,alpha)
                    batch.draw(assets.pixel,left+1f,bottom+1f,(w-2f).coerceAtLeast(1f),3f*digitHeight/28f)
                    batch.draw(assets.pixel,left,bottom-2f,2f*digitHeight/28f,3f*digitHeight/28f)
                    batch.setColor(1f,1f,1f,alpha)
                } else batch.draw(glyphs[char-'0'],left,bottom,w,digitHeight)
                left += w + .07f*digitHeight
            }
        } finally { batch.packedColor = previous }
    }
}
