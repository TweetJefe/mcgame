package org.mobachess.screen.menu

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import org.mobachess.assets.GameAssets
import org.mobachess.assets.MenuFonts
import org.mobachess.assets.MenuArt

/** Общий визуальный язык аккаунта, друзей и истории; игровые экраны используют собственную тему. */
internal class MenuAppearance(private val assets: GameAssets) : AutoCloseable {
    val fonts = MenuFonts()
    val decoration = MenuDecoration(assets.pixel)

    fun label(text: String, subdued: Boolean = false) = Label(text,
        Label.LabelStyle(fonts.body, if (subdued) MenuDecoration.MUTED else MenuDecoration.IVORY))

    fun fieldStyle() = TextField.TextFieldStyle().apply {
        font = fonts.control
        fontColor = MenuDecoration.IVORY
        messageFont = fonts.body
        messageFontColor = MenuDecoration.MUTED
        disabledFontColor = MenuDecoration.MUTED
        background = fieldBackground(.45f)
        focusedBackground = fieldBackground(1f)
        disabledBackground = fieldBackground(.2f)
        cursor = solid(MenuDecoration.CORAL).apply { minWidth = 2f }
        selection = solid(MenuDecoration.BURGUNDY)
    }

    fun primaryStyle() = TextButton.TextButtonStyle().apply {
        font = fonts.control
        fontColor = MenuDecoration.IVORY
        overFontColor = MenuDecoration.IVORY
        disabledFontColor = MenuDecoration.MUTED
        up = decoration.button(MenuDecoration.BURGUNDY, MenuDecoration.CORAL)
        over = decoration.button(Color.valueOf("743940"), MenuDecoration.IVORY)
        down = decoration.button(Color.valueOf("38202B"), MenuDecoration.CORAL)
        disabled = decoration.button(MenuDecoration.INK, MenuDecoration.BURGUNDY)
    }

    fun linkStyle() = TextButton.TextButtonStyle().apply {
        font = fonts.body
        fontColor = MenuDecoration.MUTED
        overFontColor = MenuDecoration.CORAL
        downFontColor = MenuDecoration.IVORY
        checkedFontColor = MenuDecoration.CORAL
        disabledFontColor = MenuDecoration.MUTED
    }

    fun tabStyle() = linkStyle().apply {
        font = fonts.control
        checked = object : BaseDrawable() {
            override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
                val saved = batch.packedColor
                decoration.fill(batch, MenuDecoration.CORAL, x, y, width, 2f, batch.color.a)
                batch.packedColor = saved
            }
        }
    }

    fun checkStyle() = CheckBox.CheckBoxStyle().apply {
        font = fonts.body
        fontColor = MenuDecoration.IVORY
        disabledFontColor = MenuDecoration.MUTED
        checkboxOff = checkbox(false)
        checkboxOn = checkbox(true)
    }

    fun divider() = object : BaseDrawable() {
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            decoration.divider(batch, x, y + height / 2f, width, .75f, 4f)
        }
    }

    fun secondaryStyle() = primaryStyle().apply {
        font = fonts.body
        up = decoration.button(MenuDecoration.INK, MenuDecoration.CORAL)
        over = decoration.button(MenuDecoration.BURGUNDY, MenuDecoration.IVORY)
    }

    fun navigationStyle(danger: Boolean = false) = linkStyle().apply {
        font = fonts.control
        fontColor = if (danger) MenuDecoration.CORAL else MenuDecoration.IVORY
        up = line()
        over = decoration.button(MenuDecoration.BURGUNDY, MenuDecoration.CORAL)
    }

    fun line() = object : BaseDrawable() {
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            val saved = batch.packedColor
            decoration.fill(batch, MenuDecoration.CORAL, x, y, width, 1.3f, .35f * batch.color.a)
            batch.packedColor = saved
        }
    }

    fun scrollStyle() = ScrollPane.ScrollPaneStyle().apply {
        vScroll = solid(MenuDecoration.INK).apply { minWidth = 6f }
        vScrollKnob = solid(MenuDecoration.BURGUNDY).apply { minWidth = 6f; minHeight = 32f }
    }

    fun drawBackground(batch: Batch, wide: Boolean = false) {
        batch.draw(assets.texture(MenuArt.BACKGROUND), 0f, 0f, 1600f, 900f)
        if (wide) decoration.fill(batch, MenuDecoration.INK, 0f, 0f, 1600f, 900f, .65f)
        else for (i in 0 until 50) {
            val t = (i + .5f) / 50f
            decoration.fill(batch, MenuDecoration.INK, i * 16f, 0f, 16f, 900f,
                .78f * (1f - t * t * t))
        }
    }

    private fun fieldBackground(strength: Float) = object : BaseDrawable() {
        init { leftWidth = 16f; rightWidth = 16f; topHeight = 8f; bottomHeight = 8f }
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            val saved = batch.packedColor
            val opacity = batch.color.a
            decoration.fill(batch, MenuDecoration.INK, x, y, width, height, .9f * opacity)
            decoration.frame(batch, x, y, width, height, strength * opacity)
            batch.packedColor = saved
        }
    }

    private fun checkbox(checked: Boolean) = object : BaseDrawable() {
        init { minWidth = 22f; minHeight = 22f }
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            val saved = batch.packedColor
            val opacity = batch.color.a
            decoration.fill(batch, if (checked) MenuDecoration.BURGUNDY else MenuDecoration.INK,
                x, y, width, height, opacity)
            decoration.fill(batch, MenuDecoration.CORAL, x, y, width, 1f, .7f * opacity)
            decoration.fill(batch, MenuDecoration.CORAL, x, y + height - 1f, width, 1f, .7f * opacity)
            decoration.fill(batch, MenuDecoration.CORAL, x, y, 1f, height, .7f * opacity)
            decoration.fill(batch, MenuDecoration.CORAL, x + width - 1f, y, 1f, height, .7f * opacity)
            if (checked) {
                batch.setColor(MenuDecoration.IVORY.r, MenuDecoration.IVORY.g, MenuDecoration.IVORY.b, opacity)
                batch.draw(assets.pixel, x + width * .20f, y + height * .48f,
                    0f, 0f, width * .28f, 2f, 1f, 1f, -45f, 0, 0, 1, 1, false, false)
                batch.draw(assets.pixel, x + width * .38f, y + height * .28f,
                    0f, 0f, width * .55f, 2f, 1f, 1f, 45f, 0, 0, 1, 1, false, false)
            }
            batch.packedColor = saved
        }
    }

    private fun solid(color: Color) = object : BaseDrawable() {
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            val saved = batch.packedColor
            decoration.fill(batch, color, x, y, width, height, batch.color.a)
            batch.packedColor = saved
        }
    }

    override fun close() { fonts.dispose() }
}
