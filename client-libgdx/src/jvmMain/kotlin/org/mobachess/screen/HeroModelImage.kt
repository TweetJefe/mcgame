package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Scaling
import game.heroes.HeroType
import org.mobachess.assets.GameAssets
import org.mobachess.assets.HeroNameplateArt
import org.mobachess.assets.setUiFontScale

/** В справке имя рисуется из того же источника, что и заголовок. Игровые спрайты остаются исходными. */
internal open class HeroModelImage(
    assets: GameAssets, hero: HeroType, title: String, region: TextureRegion, font: BitmapFont
) : Image(TextureRegion(region)) {
    protected val frame: TextureRegion = (drawable as TextureRegionDrawable).region
    private val plate = HeroNameplateArt.plates[hero]
    private val caption = Label(title, Label.LabelStyle(font, Color.valueOf("291611"))).apply {
        setAlignment(Align.center)
    }
    private val textWidth = caption.prefWidth
    private val background = plate?.let {
        TextureRegionDrawable(assets.uiSprite(HeroNameplateArt.PATH)).tint(Color.valueOf(it.tint))
    }

    init {
        setScaling(Scaling.fit)
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        super.draw(batch, parentAlpha)
        if (plate == null || background == null || frame.regionY + frame.regionHeight <= plate.y) return
        val sx = imageWidth / frame.regionWidth
        val sy = imageHeight / frame.regionHeight
        val left = x + imageX + (plate.x - frame.regionX) * sx
        val bottom = y + imageY + imageHeight - (plate.y + plate.height - frame.regionY) * sy
        val w = plate.width * sx
        val h = plate.height * sy

        // При раскрытии карточки нижняя часть постамента может ещё не попасть в кадр.
        val clipped = bottom < y + imageY
        if (clipped) {
            batch.flush()
            if (!clipBegin(x + imageX, y + imageY, imageWidth, imageHeight)) return
        }
        try {
            background.draw(batch, left, bottom, w, h)
            caption.setUiFontScale(minOf(w * .80f / textWidth, h * .48f / caption.style.font.capHeight))
            caption.setBounds(left, bottom + h * .025f, w, h)
            caption.draw(batch, parentAlpha * color.a)
        } finally {
            if (clipped) {
                batch.flush()
                clipEnd()
            }
        }
    }
}
