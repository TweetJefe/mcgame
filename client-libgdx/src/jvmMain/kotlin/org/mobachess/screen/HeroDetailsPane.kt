package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import org.mobachess.assets.setUiFontScale
import org.mobachess.presentation.HeroGuideEntry

/** Одна справка и точная прокрутка для каталога героев и окна поверх драфта. */
class HeroDetailsPane(entry: HeroGuideEntry, skin: Skin, showTitle: Boolean = false) :
    ScrollPane(content(entry, skin, showTitle), ScrollPaneStyle()) {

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
        private fun content(entry: HeroGuideEntry, skin: Skin, showTitle: Boolean): Table =
            Table().top().left().pad(14f).apply {
                if (showTitle) {
                    add(Label(entry.name, skin).apply {
                        color = Color.valueOf("E5C88B")
                        setUiFontScale(1.65f)
                    }).left().padBottom(28f).row()
                }
                entry.paragraphs.forEach { paragraph ->
                    add(Label(paragraph.substringBefore(" — "), skin).apply {
                        color = Color.valueOf("E5C88B")
                        setWrap(true)
                        setUiFontScale(.95f)
                    }).width(620f).left().padBottom(10f).row()
                    add(Label(paragraph.substringAfter(" — ", paragraph), skin).apply {
                        setWrap(true)
                        setUiFontScale(.85f)
                    }).width(620f).left().padBottom(24f).row()
                }
                add(Label("КД — собственные ходы. Стоимость — собственные взятия, включая пешек.\nХод применения не входит в срок эффекта.", skin, "small").apply {
                    setWrap(true)
                    color = Color.valueOf("ABB2B5")
                }).width(620f).left().padTop(8f).row()
            }
    }
}
