package org.mobachess.screen

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Slider
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets
import org.mobachess.settings.ClientSetting
import org.mobachess.settings.ClientSettings
import kotlin.math.roundToInt

class SettingsScreen(assets: GameAssets, navigation: ScreenNavigation, private val settings: ClientSettings) : SimpleScreen(assets, navigation) {
    init {
        val panel = Table().apply {
            background = this@SettingsScreen.background("202930")
            pad(36f)
        }
        panel.add(label("Настройки").apply { color = gold; setUiFontScale(1.5f) }).colspan(3).left().padBottom(32f).row()
        val names = linkedMapOf(ClientSetting.MASTER to "Общая громкость", ClientSetting.EFFECTS to "Звуковые эффекты",
            ClientSetting.MUSIC to "Музыка", ClientSetting.BRIGHTNESS to "Яркость")
        names.forEach { (setting, title) ->
            val percentage = label("${(settings[setting] * 100).roundToInt()}%")
            val style = Slider.SliderStyle().apply {
                background = background("53616B").apply { minHeight = 8f }
                knob = background("F3D392").apply { minWidth = 18f; minHeight = 30f }
                knobBefore = background("B68B4B").apply { minHeight = 8f }
            }
            val slider = Slider(setting.minimum, setting.maximum, .01f, false, style).apply {
                name = "setting-${setting.key}"
                value = settings[setting]
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: Actor?) {
                        settings[setting] = value
                        percentage.setText("${(value * 100).roundToInt()}%")
                    }
                })
            }
            panel.add(label(title)).width(270f).left().padBottom(26f)
            panel.add(slider).width(390f).height(40f).padBottom(26f).padRight(24f)
            panel.add(percentage).width(70f).right().padBottom(26f).row()
        }
        val pieceTypeToggle = button(if (settings.showPieceType) "Включено" else "Выключено", "setting-show-piece-type") {
            settings.showPieceType = !settings.showPieceType
        }
        pieceTypeToggle.addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) {
                pieceTypeToggle.setText(if (settings.showPieceType) "Включено" else "Выключено")
            }
        })
        panel.add(label("Показывать тип фигуры")).width(270f).left().padBottom(26f)
        panel.add(pieceTypeToggle).width(200f).height(44f).colspan(2).left().padBottom(26f).row()
        panel.add(label("Звуки эффектов будут добавлены позже.", true).apply { color = muted })
            .colspan(3).left().padBottom(26f).row()
        panel.add(button("Изменить сервер", "server-change", navigation::serverAddress))
            .width(360f).height(52f).colspan(3).left().padBottom(16f).row()
        panel.add(button("Назад", "back", navigation::menu)).width(200f).height(52f).colspan(3).left()
        root.add(panel)
    }
}
