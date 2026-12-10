package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import org.mobachess.assets.setUiFontScale
import org.mobachess.presentation.HeroGuideEntry
import org.mobachess.screen.menu.MenuDecoration

/** Одна справка и точная прокрутка для каталога героев и окна поверх драфта. */
class HeroDetailsPane(entry: HeroGuideEntry, skin: Skin, showTitle: Boolean = false,
                      font: BitmapFont? = null, scrollStyle: ScrollPaneStyle = ScrollPaneStyle()) :
    ScrollPane(content(entry, skin, showTitle, font), scrollStyle) {

    init {
        setScrollingDisabled(true, false)
        setFadeScrollBars(false)
        // Трекпад уже задаёт движение серией дельт. Не догоняем цель после жеста
        // и не добавляем собственную инерцию или возврат из-за границы текста.
        setSmoothScrolling(false)
        setFlingTime(0f)
        setOverscroll(false, false)
    }

    // Фиксированный шаг сохраняет дробные дельты и не зависит от длины описания.
    override fun getMouseWheelY() = 36f

    companion object {
        private fun content(entry: HeroGuideEntry, skin: Skin, showTitle: Boolean, font: BitmapFont?): Table =
            Table().top().left().pad(10f, 4f, 20f, 24f).apply {
                val textFont = font ?: skin.get("default", Label.LabelStyle::class.java).font
                val textScale = if (font == null) .84f else 1.16f
                fun text(value: String, heading: Boolean = false) = Label(value,
                    Label.LabelStyle(textFont, if (heading) MenuDecoration.BURGUNDY else Color.valueOf("3B3030"))).apply {
                    setWrap(true)
                    setUiFontScale(if (heading) textScale * 1.08f else textScale)
                }
                if (showTitle) {
                    add(text(entry.name, true)).growX().minWidth(0f).left().padBottom(28f).row()
                }
                entry.paragraphs.forEach { paragraph ->
                    add(text(paragraph.substringBefore(" — "), true)).growX().minWidth(0f).left().padBottom(10f).row()
                    add(text(paragraph.substringAfter(" — ", paragraph))).growX().minWidth(0f).left().padBottom(28f).row()
                }
                add(text("КД — собственные ходы. Стоимость — собственные взятия, включая пешек.\nХод применения не входит в срок эффекта.").apply {
                    color = Color.valueOf("806B65")
                    setUiFontScale(textScale * .9f)
                }).growX().minWidth(0f).left().padTop(12f).row()
            }
    }
}
