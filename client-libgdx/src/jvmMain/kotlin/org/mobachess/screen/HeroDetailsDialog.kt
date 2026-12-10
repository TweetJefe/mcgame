package org.mobachess.screen

import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Dialog
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.Window
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Scaling
import game.heroes.HeroType
import org.mobachess.assets.GameAssets
import org.mobachess.assets.setUiFontScale
import org.mobachess.presentation.HeroGuide
import org.mobachess.presentation.help.HeroAbilityHelp

/** Публичная справка открывается поверх драфта, не меняя сессию и её часы. */
class HeroDetailsDialog(private val assets: GameAssets, private val skin: Skin) {
    fun show(stage: Stage, heroId: String): Dialog? {
        if (HeroAbilityHelp.guide(heroId) == null) return null
        val entry = HeroGuide().entry(heroId)
        val style = Window.WindowStyle(assets.font, Color.valueOf("E5C88B"), surface("17212CF5")).apply {
            stageBackground = surface("000000AA")
        }
        val dialog = Dialog(entry.name, style).apply {
            name = "hero-details-dialog"
            isModal = true
            isMovable = false
            pad(22f)
        }
        val text = Table().top().left().pad(14f)
        entry.paragraphs.forEach { paragraph ->
            text.add(Label(paragraph.substringBefore(" — "), skin).apply {
                color = Color.valueOf("E5C88B"); setWrap(true); setUiFontScale(.95f)
            }).width(620f).left().padBottom(10f).row()
            text.add(Label(paragraph.substringAfter(" — ", paragraph), skin).apply {
                setWrap(true); setUiFontScale(.85f)
            }).width(620f).left().padBottom(24f).row()
        }
        val scroll = object : ScrollPane(text, ScrollPane.ScrollPaneStyle()) {
            // Шаг по высоте окна слишком велик для частых дробных событий трекпада.
            override fun getMouseWheelY() = 36f
        }.apply {
            name = "hero-details-scroll"
            setScrollingDisabled(true, false)
            setFadeScrollBars(false)
        }
        HeroType.entries.firstOrNull { it.name == heroId }?.let(assets::heroSprite)?.let { sprite ->
            dialog.contentTable.add(Image(sprite).apply { setScaling(Scaling.fit) })
                .width(300f).height(540f).padRight(20f)
        }
        dialog.contentTable.add(scroll).width(660f).height(540f)
        dialog.button(TextButton("Закрыть", skin)).key(Input.Keys.ESCAPE, false)
        dialog.show(stage)
        stage.scrollFocus = scroll
        return dialog
    }

    private fun surface(hex: String) = TextureRegionDrawable(TextureRegion(assets.pixel)).tint(Color.valueOf(hex))
}
