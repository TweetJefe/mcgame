package org.mobachess.screen.menu

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.TextButton

/** Подписи составной карточки следуют тем же состояниям, что и текст общей кнопки. */
internal class ControlCard(skin: Skin) : TextButton("", skin) {
    private val captions = mutableListOf<Label>()

    init { clearChildren() }

    fun caption(label: Label): Label = label.also {
        it.style = Label.LabelStyle(it.style)
        captions += it
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        val fontColor = getFontColor()
        captions.forEach { it.style.fontColor = fontColor }
        super.draw(batch, parentAlpha)
    }
}
