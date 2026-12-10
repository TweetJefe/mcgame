package org.mobachess.screen

import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Scaling
import com.badlogic.gdx.utils.Align
import org.mobachess.screen.menu.MenuDecoration

/** Портрет ограничен UV-рамкой: модель приближена и не выходит в соседнюю карточку. */
class HeroPortraitCard(val fullRegion: TextureRegion, title: String, font: BitmapFont,
                       decoration: MenuDecoration, choose: (HeroPortraitCard) -> Unit) : Button(cardStyle(decoration)) {
    val portraitRegion: TextureRegion
    private val portrait: Image

    init {
        val cropHeight = (fullRegion.regionHeight * .62f).toInt().coerceAtLeast(1)
        val cropWidth = (cropHeight * 122f / 139f).toInt().coerceIn(1, fullRegion.regionWidth)
        val left = (fullRegion.regionWidth - cropWidth) / 2
        val top = (fullRegion.regionHeight * .035f).toInt()
        portraitRegion = TextureRegion(fullRegion.texture, fullRegion.regionX + left, fullRegion.regionY + top,
            cropWidth, cropHeight.coerceAtMost(fullRegion.regionHeight - top))
        portrait = Image(TextureRegionDrawable(portraitRegion)).apply { setScaling(Scaling.fill) }
        pad(9f, 9f, 0f, 9f)
        add(portrait).grow().row()
        add(Label(title, Label.LabelStyle(font, MenuDecoration.BURGUNDY)).apply {
            setAlignment(Align.center)
            setEllipsis(true)
        }).minWidth(0f).growX().height(38f)
        setProgrammaticChangeEvents(false)
        addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) { choose(this@HeroPortraitCard) }
        })
    }

    fun portraitBounds(): Rectangle {
        val source = portrait.localToStageCoordinates(Vector2())
        return Rectangle(source.x, source.y, portrait.width, portrait.height)
    }

    companion object {
        private fun cardStyle(decoration: MenuDecoration) = ButtonStyle().apply {
            up = frame(decoration, Color.valueOf("F3E9D9"), Color.valueOf("CBB9A5"), false)
            over = frame(decoration, Color.valueOf("FFF5E7"), MenuDecoration.CORAL, true)
            down = frame(decoration, Color.valueOf("E5D2BC"), MenuDecoration.BURGUNDY, true)
            checked = frame(decoration, Color.valueOf("F3E3D0"), MenuDecoration.BURGUNDY, true)
            checkedOver = over
        }

        private fun frame(decoration: MenuDecoration, fill: Color, line: Color, emphasized: Boolean) = object : BaseDrawable() {
            override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
                val saved = batch.packedColor
                val alpha = batch.color.a
                decoration.fill(batch, MenuDecoration.BURGUNDY, x + 3f, y - 4f, width, height, .09f * alpha)
                decoration.fill(batch, fill, x, y, width, height, alpha)
                decoration.fill(batch, line, x, y, width, 1f, alpha)
                decoration.fill(batch, line, x, y + height - 1f, width, 1f, alpha)
                decoration.fill(batch, line, x, y, 1f, height, alpha)
                decoration.fill(batch, line, x + width - 1f, y, 1f, height, alpha)
                if (emphasized) decoration.fill(batch, line, x + 9f, y + 37f, width - 18f, 2f, alpha)
                batch.packedColor = saved
            }
        }
    }
}
