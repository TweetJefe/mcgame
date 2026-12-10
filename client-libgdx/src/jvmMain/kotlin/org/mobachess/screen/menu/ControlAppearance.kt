package org.mobachess.screen.menu

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.ui.Window
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable

internal interface ControlDrawable

/** Общие контролы используют палитру меню; текстура и шрифты остаются у вызывающего экрана. */
class ControlAppearance(private val pixel: Texture) {
    enum class Emphasis { SECONDARY, PRIMARY, DANGER }

    private val decoration = MenuDecoration(pixel)
    private val cream = Color.valueOf("E8D9C1")
    private val creamHover = Color.valueOf("F5E9D3")
    private val creamPressed = Color.valueOf("CDB39E")
    private val line = Color.valueOf("AE8778")
    private val text = Color.valueOf("38252B")
    private val disabledFill = Color.valueOf("A6988C")
    private val disabledText = Color.valueOf("5E5352")
    private val panelFill = Color.valueOf("2D2027")

    fun textButtonStyle(font: BitmapFont, emphasis: Emphasis = Emphasis.SECONDARY): TextButton.TextButtonStyle =
        TextButton.TextButtonStyle().apply {
            this.font = font
            val primary = emphasis != Emphasis.SECONDARY
            val base = if (primary) MenuDecoration.BURGUNDY else cream
            val hover = if (primary) Color.valueOf("713D44") else creamHover
            val pressed = if (primary) Color.valueOf("3E202B") else MenuDecoration.BURGUNDY
            val edge = if (primary) MenuDecoration.CORAL else line
            fontColor = if (primary) MenuDecoration.IVORY else text
            overFontColor = fontColor
            downFontColor = if (primary) fontColor else MenuDecoration.IVORY
            focusedFontColor = fontColor
            checkedFontColor = MenuDecoration.IVORY
            checkedOverFontColor = MenuDecoration.IVORY
            checkedDownFontColor = MenuDecoration.IVORY
            checkedFocusedFontColor = MenuDecoration.IVORY
            disabledFontColor = disabledText
            up = surface(base, edge)
            over = surface(hover, MenuDecoration.CORAL, accent = true)
            down = surface(pressed, MenuDecoration.CORAL, pressed = true)
            focused = surface(base, MenuDecoration.CORAL, focus = true)
            checked = surface(MenuDecoration.BURGUNDY, MenuDecoration.CORAL, accent = true)
            checkedOver = surface(hover.takeIf { primary } ?: Color.valueOf("713D44"), MenuDecoration.IVORY, accent = true)
            checkedDown = surface(Color.valueOf("3E202B"), MenuDecoration.CORAL, pressed = true)
            checkedFocused = surface(MenuDecoration.BURGUNDY, MenuDecoration.IVORY, focus = true)
            disabled = surface(disabledFill, Color.valueOf("84766E"), disabled = true)
            pressedOffsetY = -1f
            if (emphasis == Emphasis.DANGER) {
                up = surface(Color.valueOf("39232B"), MenuDecoration.CORAL, accent = true)
                fontColor = Color.valueOf("F0B1A1")
                overFontColor = MenuDecoration.IVORY
            }
        }

    /** Карточки не получают внутренних отступов: геометрией содержимого владеет экран. */
    fun cardStyle() = Button.ButtonStyle().apply {
        up = surface(cream, line, padding = 0f)
        over = surface(creamHover, MenuDecoration.CORAL, accent = true, padding = 0f)
        down = surface(creamPressed, MenuDecoration.CORAL, pressed = true, padding = 0f)
        checked = surface(MenuDecoration.BURGUNDY, MenuDecoration.CORAL, accent = true, padding = 0f)
        focused = surface(cream, MenuDecoration.CORAL, focus = true, padding = 0f)
        checkedFocused = surface(MenuDecoration.BURGUNDY, MenuDecoration.IVORY, focus = true, padding = 0f)
        disabled = surface(disabledFill, line, disabled = true, padding = 0f)
    }

    fun fieldStyle(font: BitmapFont, messageFont: BitmapFont): TextField.TextFieldStyle = TextField.TextFieldStyle().apply {
        this.font = font
        fontColor = text
        this.messageFont = messageFont
        messageFontColor = Color.valueOf("796764")
        disabledFontColor = disabledText
        background = surface(cream, line)
        focusedBackground = surface(creamHover, MenuDecoration.CORAL, focus = true)
        disabledBackground = surface(disabledFill, line, disabled = true)
        cursor = solid(MenuDecoration.BURGUNDY).apply { minWidth = 2f }
        selection = solid(Color.valueOf("D9A69A"))
    }

    fun windowStyle(font: BitmapFont) = Window.WindowStyle(font, MenuDecoration.IVORY, panel()).apply {
        stageBackground = solid(MenuDecoration.INK, .72f)
    }

    fun panel() = object : BaseDrawable() {
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            val saved = batch.packedColor
            val opacity = batch.color.a
            decoration.fill(batch, MenuDecoration.INK, x, y - 4f, width, height, .35f * opacity)
            decoration.fill(batch, panelFill, x, y, width, height, .97f * opacity)
            decoration.frame(batch, x, y, width, height, .55f * opacity)
            decoration.fill(batch, MenuDecoration.CORAL, x + 24f, y + height - 2f, (width - 48f).coerceAtLeast(0f), 2f, .65f * opacity)
            batch.packedColor = saved
        }
    }

    private fun solid(color: Color, alpha: Float = 1f) = object : BaseDrawable() {
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            val saved = batch.packedColor
            decoration.fill(batch, color, x, y, width, height, alpha * batch.color.a)
            batch.packedColor = saved
        }
    }

    private fun surface(fill: Color, edge: Color, accent: Boolean = false, focus: Boolean = false,
                        pressed: Boolean = false, disabled: Boolean = false, padding: Float = 14f) = object : BaseDrawable(), ControlDrawable {
        init { leftWidth = padding; rightWidth = padding; topHeight = 5f; bottomHeight = 5f }
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            val saved = batch.packedColor
            val opacity = batch.color.a
            val red = batch.color.r
            val green = batch.color.g
            val blue = batch.color.b
            fun paint(color: Color, px: Float, py: Float, w: Float, h: Float, alpha: Float) =
                tintedFill(batch, color, px, py, w, h, alpha, red, green, blue)
            fun shape(color: Color, px: Float, py: Float, w: Float, h: Float, cut: Float, alpha: Float) =
                chamfer(batch, color, px, py, w, h, cut, alpha, red, green, blue)
            val cut = minOf(5f, height / 5f, width / 5f)
            if (!pressed && !disabled) shape(MenuDecoration.INK, x, y - 3f, width, height, cut, .28f * opacity)
            shape(edge, x, y, width, height, cut, opacity)
            shape(fill, x + 1f, y + 1f, width - 2f, height - 2f, (cut - 1f).coerceAtLeast(0f), opacity)
            if (!disabled) {
                paint(Color.WHITE, x + cut, y + height - 2f, (width - cut * 2f).coerceAtLeast(0f), 1f,
                    (if (pressed) .08f else .20f) * opacity)
                paint(MenuDecoration.INK, x + cut, y + 1f, (width - cut * 2f).coerceAtLeast(0f), 1f, .13f * opacity)
            }
            if (accent) paint(edge, x + cut + 7f, y + 2f, (width - cut * 2f - 14f).coerceAtLeast(0f), 2f, .8f * opacity)
            if (focus) {
                val inset = 4f
                paint(edge, x + inset + cut, y + inset, (width - 2f * (inset + cut)).coerceAtLeast(0f), 1f, opacity)
                paint(edge, x + inset + cut, y + height - inset - 1f, (width - 2f * (inset + cut)).coerceAtLeast(0f), 1f, opacity)
                paint(edge, x + inset, y + inset + cut, 1f, (height - 2f * (inset + cut)).coerceAtLeast(0f), opacity)
                paint(edge, x + width - inset - 1f, y + inset + cut, 1f, (height - 2f * (inset + cut)).coerceAtLeast(0f), opacity)
            }
            batch.packedColor = saved
        }
    }

    private fun tintedFill(batch: Batch, color: Color, x: Float, y: Float, width: Float, height: Float,
                           opacity: Float, red: Float, green: Float, blue: Float) {
        batch.setColor(color.r * red, color.g * green, color.b * blue, opacity)
        batch.draw(pixel, x, y, width, height)
    }

    private fun chamfer(batch: Batch, color: Color, x: Float, y: Float, width: Float, height: Float,
                        cut: Float, opacity: Float, red: Float, green: Float, blue: Float) {
        tintedFill(batch, color, x, y + cut, width, (height - cut * 2f).coerceAtLeast(0f), opacity, red, green, blue)
        for (i in 0 until 5) {
            val step = cut / 5f
            val inset = cut - (i + .5f) * step
            val span = (width - inset * 2f).coerceAtLeast(0f)
            tintedFill(batch, color, x + inset, y + i * step, span, step, opacity, red, green, blue)
            tintedFill(batch, color, x + inset, y + height - (i + 1f) * step, span, step, opacity, red, green, blue)
        }
    }
}
