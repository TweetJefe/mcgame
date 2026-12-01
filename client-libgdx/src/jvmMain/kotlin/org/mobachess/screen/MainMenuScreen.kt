package org.mobachess.screen

import org.mobachess.assets.GameAssets
import org.mobachess.assets.MenuArt
import org.mobachess.presentation.HeroCatalog
import org.mobachess.render.MenuBoardPreviewRenderer

class MainMenuScreen(assets: GameAssets, navigation: ScreenNavigation, catalog: HeroCatalog) : SimpleScreen(assets, navigation) {
    private val preview = MenuBoardPreviewRenderer(assets)

    init {
        val actions = mapOf<String, () -> Unit>("play" to {}, "heroes" to navigation::heroes,
            "sandbox" to navigation::sandbox, "settings" to navigation::settings, "about" to {})
        MenuArt.buttons.entries.forEachIndexed { index, (id, path) ->
            stage.addActor(MenuImageButton(assets.uiSprite(path), actions.getValue(id)) { entered -> preview.hover(id, entered) }.apply {
                name = id
                setBounds(80f, 760f - index * 96f, 320f, 66f)
            })
        }
    }

    override fun update(delta: Float) = preview.update(delta)

    override fun dispose() { preview.dispose(); super.dispose() }

    override fun drawBackground() {
        batch.draw(assets.texture(MenuArt.BACKGROUND), 0f, 0f, 1600f, 900f)
        preview.draw(batch)
    }
}
