package org.mobachess.screen

import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Dialog
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.Window
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import org.mobachess.assets.GameAssets
import org.mobachess.assets.setUiFontScale
import org.mobachess.presentation.help.ItemGuide

class ItemDetailsDialog(private val assets: GameAssets, private val skin: Skin) {
    fun show(stage: Stage, itemId: String? = null): Dialog {
        val style = Window.WindowStyle(assets.font, Color.valueOf("E5C88B"), surface("17212CF5")).apply {
            stageBackground = surface("000000AA")
        }
        val dialog = Dialog("Предметы", style).apply {
            name = "item-details-dialog"; isModal = true; isMovable = false; pad(24f)
        }
        val content = Table().top().left().pad(14f)
        val entries = itemId?.let(ItemGuide::entry)?.let(::listOf) ?: ItemGuide.entries
        entries.forEach { entry ->
            val heading = Table()
            assets.itemImage(entry.itemId, "item-guide-icon-${entry.itemId}")?.let { heading.add(it).size(54f).padRight(14f) }
            heading.add(Label(entry.name, skin).apply { color = Color.valueOf("E5C88B") }).left().expandX()
            heading.add(Label("Стоимость: ${entry.price} зол.", skin, "small"))
            content.add(heading).growX().padBottom(12f).row()
            content.add(Label(entry.description, skin).apply { setWrap(true); setUiFontScale(.88f) })
                .width(740f).left().padBottom(30f).row()
        }
        val scroll = ScrollPane(content, ScrollPane.ScrollPaneStyle()).apply {
            name = "item-details-scroll"; setScrollingDisabled(true, false); setFadeScrollBars(false)
        }
        dialog.contentTable.add(scroll).width(780f).height(if (itemId == null) 530f else 260f)
        dialog.button(TextButton("Закрыть", skin)).key(Input.Keys.ESCAPE, false)
        dialog.show(stage)
        stage.scrollFocus = scroll
        return dialog
    }

    private fun surface(hex: String) = TextureRegionDrawable(TextureRegion(assets.pixel)).tint(Color.valueOf(hex))
}
