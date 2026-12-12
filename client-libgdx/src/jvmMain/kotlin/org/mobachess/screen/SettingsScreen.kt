package org.mobachess.screen

import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import org.mobachess.assets.GameAssets
import org.mobachess.assets.setUiFontScale
import org.mobachess.screen.menu.MenuDecoration
import org.mobachess.settings.ClientSettings

class SettingsScreen(
    assets: GameAssets,
    navigation: ScreenNavigation,
    settings: ClientSettings,
    playtestMode: Boolean = false,
) : SimpleScreen(assets, navigation) {
    init {
        val content = Table()
        content.add(label("ПАРАМЕТРЫ КЛИЕНТА", true).apply { color = MenuDecoration.CORAL })
            .left().padBottom(10f).row()
        content.add(label("Настройки").apply {
            color = MenuDecoration.IVORY
            setUiFontScale(1.85f)
        }).left().padBottom(12f).row()
        content.add(label("Звук и изображение — так, как удобно вам.", true).apply { color = muted })
            .left().padBottom(24f).row()
        content.add(SettingsPanel(assets, settings)).width(900f).row()
        val footer = Table()
        footer.add(button("Назад", "back", navigation::menu).apply {
            style = skin.get("primary", TextButton.TextButtonStyle::class.java)
        }).width(180f).height(48f).padRight(12f)
        if (!playtestMode) {
            footer.add(button("Изменить сервер", "server-change", navigation::serverAddress))
                .width(240f).height(48f)
        }
        footer.add(label("Сохраняется автоматически", true).apply { color = muted }).right().expandX()
        content.add(footer).growX().padTop(22f)
        root.add(content)
    }
}
