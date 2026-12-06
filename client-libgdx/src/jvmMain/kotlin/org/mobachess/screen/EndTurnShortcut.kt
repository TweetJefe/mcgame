package org.mobachess.screen

import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter

/** Одно действие на нажатие, включая нажатие, начавшееся при открытом окне. */
internal class EndTurnShortcut(private val blocked: () -> Boolean, private val action: () -> Unit) : InputAdapter() {
    private val held = mutableSetOf<Int>()

    override fun keyDown(keycode: Int): Boolean {
        if (keycode != Input.Keys.ENTER && keycode != Input.Keys.NUMPAD_ENTER) return false
        val firstPress = held.add(keycode)
        if (blocked()) return false
        if (firstPress && held.size == 1) action()
        return true
    }

    override fun keyUp(keycode: Int): Boolean = held.remove(keycode)
}
