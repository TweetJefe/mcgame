package org.mobachess.screen

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.Window
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.utils.Align
import org.mobachess.assets.GameAssets
import org.mobachess.assets.setUiFontScale
import org.mobachess.screen.menu.ControlAppearance
import org.mobachess.settings.ClientSettings

/** Настройки живут в Stage матча: открытие окна не меняет экран и не пересоздаёт сессию. */
internal class MatchSettingsOverlay(
    assets: GameAssets,
    settings: ClientSettings,
    appearance: ControlAppearance,
    private val onBack: () -> Unit,
) : Window("Настройки", appearance.windowStyle(assets.font)) {
    private val panel = SettingsPanel(assets, settings)

    init {
        name = "match-settings-overlay"
        isModal = true
        isMovable = false
        isVisible = false
        titleLabel.setUiFontScale(.95f)
        titleLabel.setAlignment(Align.left)
        titleTable.padLeft(24f).padRight(24f)
        pad(42f, 24f, 24f, 24f)
        add(panel).width(900f).row()
        add(TextButton("Назад в меню матча", appearance.textButtonStyle(assets.font)).apply {
            name = "match-settings-back"
            label.setUiFontScale(.84f)
            setProgrammaticChangeEvents(false)
            addListener(object : ChangeListener() {
                override fun changed(event: ChangeEvent?, actor: Actor?) { back() }
            })
        }).width(320f).height(48f).padTop(20f)
        pack()
    }

    fun open() {
        stage?.unfocusAll()
        isVisible = true
        pack()
        stage?.let {
            setPosition((it.width - width) / 2f, (it.height - height) / 2f)
            it.keyboardFocus = panel.findActor("setting-master")
        }
        toFront()
    }

    fun close() {
        isVisible = false
        stage?.unfocusAll()
    }

    fun back() {
        if (!isVisible) return
        close()
        onBack()
    }
}
