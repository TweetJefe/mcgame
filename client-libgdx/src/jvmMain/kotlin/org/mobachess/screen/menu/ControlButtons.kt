package org.mobachess.screen.menu

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener

/** Команда завершается отпусканием; программный сброс checked не повторяет действие. */
internal fun <T : Button> T.bindCommand(action: () -> Unit): T = apply {
    setProgrammaticChangeEvents(false)
    clearPressOnRelease()
    addListener(object : ChangeListener() {
        override fun changed(event: ChangeEvent?, actor: Actor?) {
            isChecked = false
            clickListener.isVisualPressed = false
            if (!isDisabled) action()
        }
    })
}

/** Выбор хранится у модели; обработчик восстанавливает все кнопки ряда из неё. */
internal fun <T : Button> T.bindSelection(action: () -> Unit): T = apply {
    setProgrammaticChangeEvents(false)
    clearPressOnRelease()
    addListener(object : ChangeListener() {
        override fun changed(event: ChangeEvent?, actor: Actor?) {
            clickListener.isVisualPressed = false
            if (!isDisabled) action()
        }
    })
}

private fun Button.clearPressOnRelease() {
    addListener(object : InputListener() {
        override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int): Boolean =
            clickListener.pressedPointer == pointer && clickListener.pressedButton == button

        override fun touchUp(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int) {
            // У disabled и отменённого клика нет ChangeEvent, но визуальный press тоже должен завершиться.
            clickListener.isVisualPressed = false
        }
    })
}
