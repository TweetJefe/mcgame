package org.mobachess.screen

import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Slider
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import org.mobachess.assets.GameAssets
import org.mobachess.assets.setUiFontScale
import org.mobachess.screen.menu.ControlAppearance
import org.mobachess.settings.ClientSetting
import org.mobachess.settings.ClientSettings
import kotlin.math.roundToInt

/** Только клиентские настройки. Шрифты и текстура принадлежат GameAssets, панель их не освобождает. */
class SettingsPanel(assets: GameAssets, private val settings: ClientSettings) : Table() {
    private val appearance = ControlAppearance(assets)
    private val ink = Color.valueOf("38252B")
    private val muted = Color.valueOf("7D6966")
    private val burgundy = Color.valueOf("522631")
    private val coral = Color.valueOf("D57567")
    private val ivory = Color.valueOf("F6EBD8")
    private val line = Color.valueOf("CDB7A5")

    init {
        name = "client-settings-panel"
        background = appearance.cardStyle().up
        pad(30f, 36f, 26f, 36f)
        defaults().growX()

        fun text(value: String, small: Boolean = false, color: Color = ink) = Label(value,
            Label.LabelStyle(if (small) assets.small else assets.font, color))

        fun divider() = add(Table().apply {
            background = TextureRegionDrawable(TextureRegion(assets.pixel)).tint(line)
        }).height(1f).padTop(22f).padBottom(22f).row()

        fun heading(title: String, index: String) {
            val row = Table()
            row.add(text(index, true, coral)).width(32f).left()
            row.add(text(title, color = burgundy).apply { setUiFontScale(1.05f) }).left().expandX()
            add(row).padBottom(18f).row()
        }

        fun sliderRow(setting: ClientSetting, title: String, last: Boolean = false) {
            val valueLabel = text("${(settings[setting] * 100).roundToInt()}%", color = burgundy).apply {
                name = "setting-${setting.key}-value"
                setUiFontScale(.86f)
                setAlignment(Align.right)
            }
            val row = Table()
            row.add(text(title).apply { setUiFontScale(.9f) }).left().expandX()
            row.add(valueLabel).width(62f).right()
            add(row).padBottom(5f).row()
            val regularKnob = knob(assets, false)
            val focusedKnob = knob(assets, true)
            val style = Slider.SliderStyle().apply {
                background = track(assets, line)
                knobBefore = track(assets, burgundy)
                knob = regularKnob
                knobOver = focusedKnob
                knobDown = focusedKnob
            }
            val slider = Slider(setting.minimum, setting.maximum, .01f, false, style).apply {
                name = "setting-${setting.key}"
                value = settings[setting]
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: Actor?) {
                        settings[setting] = value
                        valueLabel.setText("${(value * 100).roundToInt()}%")
                    }
                })
                addListener(object : FocusListener() {
                    override fun keyboardFocusChanged(event: FocusEvent?, actor: Actor?, focused: Boolean) {
                        style.knob = if (focused) focusedKnob else regularKnob
                    }
                })
                addListener(object : InputListener() {
                    override fun touchDown(event: InputEvent?, x: Float, y: Float, pointer: Int, button: Int): Boolean {
                        if (!isDisabled) stage.keyboardFocus = this@apply
                        return false
                    }
                    override fun keyDown(event: InputEvent?, keycode: Int): Boolean {
                        if (isDisabled) return false
                        when (keycode) {
                            Input.Keys.LEFT, Input.Keys.DOWN -> value -= stepSize
                            Input.Keys.RIGHT, Input.Keys.UP -> value += stepSize
                            Input.Keys.HOME -> value = minValue
                            Input.Keys.END -> value = maxValue
                            else -> return false
                        }
                        return true
                    }
                })
            }
            add(slider).height(28f).padBottom(if (last) 0f else 12f).row()
        }

        heading("Звук", "01")
        sliderRow(ClientSetting.MASTER, "Общая громкость")
        sliderRow(ClientSetting.EFFECTS, "Звуковые эффекты")
        sliderRow(ClientSetting.MUSIC, "Музыка", true)
        divider()
        heading("Изображение", "02")
        sliderRow(ClientSetting.BRIGHTNESS, "Яркость", true)

        val pieceTypeToggle = TextButton("", appearance.textButtonStyle(assets.font)).apply {
            name = "setting-show-piece-type"
            label.setUiFontScale(.78f)
            setProgrammaticChangeEvents(false)
            isChecked = settings.showPieceType
            fun updateText() { setText(if (isChecked) "Включено" else "Выключено") }
            updateText()
            addListener(object : ChangeListener() {
                override fun changed(event: ChangeEvent?, actor: Actor?) {
                    settings.showPieceType = !settings.showPieceType
                    isChecked = settings.showPieceType
                    updateText()
                }
            })
        }
        val toggleRow = Table()
        val toggleDescription = Table()
        toggleDescription.add(text("Тип фигуры").apply { setUiFontScale(.9f) }).left().row()
        toggleDescription.add(text("Значки пешки, коня и других фигур", true, muted)).left().padTop(4f)
        toggleRow.add(toggleDescription).left().expandX()
        toggleRow.add(pieceTypeToggle).width(160f).height(42f)
        add(toggleRow).padTop(18f).row()
    }

    override fun getPrefWidth(): Float = 900f

    private fun track(assets: GameAssets, color: Color) = object : BaseDrawable() {
        init { minHeight = 5f }
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            val saved = batch.packedColor
            batch.setColor(color.r * batch.color.r, color.g * batch.color.g, color.b * batch.color.b, batch.color.a)
            assets.uiShapes.draw(batch) { assets.uiShapes.rectangle(batch, x, y, width, height, height / 2f) }
            batch.packedColor = saved
        }
    }

    private fun knob(assets: GameAssets, focused: Boolean) = object : BaseDrawable() {
        init { minWidth = 24f; minHeight = 24f }
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            val saved = batch.packedColor
            val red = batch.color.r
            val green = batch.color.g
            val blue = batch.color.b
            val opacity = batch.color.a
            val centerX = x + width / 2f
            val centerY = y + height / 2f
            fun circle(radius: Float, color: Color, offsetY: Float = 0f, alpha: Float = 1f) {
                batch.setColor(color.r * red, color.g * green, color.b * blue, alpha * opacity)
                assets.uiShapes.circle(batch, centerX, centerY + offsetY, radius)
            }
            assets.uiShapes.draw(batch) {
                circle(11f, ink, -2f, .18f)
                if (focused) circle(12f, coral)
                circle(if (focused) 10f else 11f, burgundy)
                circle(if (focused) 7f else 8f, ivory)
            }
            batch.packedColor = saved
        }
    }
}
