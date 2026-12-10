package org.mobachess.screen

import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Dialog
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.Window
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Scaling
import game.heroes.HeroType
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.HeroGuide
import org.mobachess.presentation.help.HeroAbilityHelp
import org.mobachess.screen.menu.MenuDecoration

/** Публичная справка открывается поверх драфта, не меняя сессию и её часы. */
class HeroDetailsDialog(private val assets: GameAssets, private val skin: Skin) {
    fun show(stage: Stage, heroId: String): Dialog? {
        if (HeroAbilityHelp.guide(heroId) == null) return null
        val entry = HeroGuide().entry(heroId)
        val style = Window.WindowStyle(assets.font, MenuDecoration.BURGUNDY, surface("EDE1CE")).apply {
            stageBackground = surface("121014BB")
        }
        val dialog = Dialog(entry.name, style).apply {
            name = "hero-details-dialog"
            isModal = true
            isMovable = false
            pad(66f, 30f, 24f, 30f)
        }
        val width = minOf(1100f, stage.width - 80f)
        val bodyHeight = minOf(580f, stage.height - 230f)
        val portraitWidth = if (width >= 1000f) 300f else 220f
        val scrollStyle = ScrollPane.ScrollPaneStyle().apply {
            vScroll = surface("D7C2AC").apply { minWidth = 4f }
            vScrollKnob = surface("A76C65").apply { minWidth = 4f; minHeight = 42f }
        }
        val scroll = HeroDetailsPane(entry, skin, scrollStyle = scrollStyle).apply {
            name = "hero-details-scroll"
        }
        HeroType.entries.firstOrNull { it.name == heroId }?.let(assets::heroSprite)?.let { sprite ->
            dialog.contentTable.add(Image(sprite).apply { setScaling(Scaling.fit) })
                .width(portraitWidth).height(bodyHeight).padRight(30f)
        }
        dialog.contentTable.add(scroll).width(width - portraitWidth - 90f).height(bodyHeight)
        val close = TextButton("Закрыть", TextButton.TextButtonStyle().apply {
            font = assets.small
            fontColor = MenuDecoration.IVORY
            up = surface("522631"); over = surface("743940"); down = surface("38202B")
        }).apply { name = "hero-details-close" }
        dialog.buttonTable.padTop(20f).defaults().width(180f).height(46f)
        dialog.button(close).key(Input.Keys.ESCAPE, false)
        dialog.show(stage)
        stage.scrollFocus = scroll
        return dialog
    }

    private fun surface(hex: String) = TextureRegionDrawable(TextureRegion(assets.pixel)).tint(Color.valueOf(hex))
}
