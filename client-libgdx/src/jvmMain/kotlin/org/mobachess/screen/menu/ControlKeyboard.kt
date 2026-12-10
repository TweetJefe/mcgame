package org.mobachess.screen.menu

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Slider
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.ui.Window

/** Tab и активация относятся только к общим контролам и не забирают игровые shortcuts. */
internal fun installControlKeyboard(stage: Stage) {
    var pressed: TextButton? = null
    fun visible(actor: Actor) = generateSequence(actor) { it.parent }.all { it.isVisible }
    fun controls(actor: Actor): List<Actor> = buildList {
        if (!visible(actor)) return@buildList
        when (actor) {
            is TextButton -> if (actor.style.up is ControlDrawable && !actor.isDisabled) add(actor)
            is TextField -> if (actor.style.background is ControlDrawable && !actor.isDisabled) add(actor)
            is Slider -> if (!actor.isDisabled) add(actor)
        }
        if (actor is Group) actor.children.forEach { addAll(controls(it)) }
    }
    stage.addCaptureListener(object : InputListener() {
        override fun keyDown(event: InputEvent, keycode: Int): Boolean {
            if (keycode != Input.Keys.TAB) return false
            val focus = stage.keyboardFocus
            if (focus is TextField && focus.style.background !is ControlDrawable) return false
            val modal = stage.actors.filterIsInstance<Window>().lastOrNull { it.isVisible && it.isModal }
            val candidates = controls(modal ?: stage.root)
            if (candidates.isEmpty()) return false
            val current = candidates.indexOf(stage.keyboardFocus)
            val backwards = Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT)
            val next = if (backwards) (if (current < 0) candidates.size else current) - 1 else current + 1
            stage.keyboardFocus = candidates[(next + candidates.size) % candidates.size]
            event.stop()
            return true
        }
    })
    stage.addListener(object : InputListener() {
        override fun keyDown(event: InputEvent, keycode: Int): Boolean {
            if (keycode != Input.Keys.ENTER && keycode != Input.Keys.SPACE) return false
            val button = stage.keyboardFocus as? TextButton ?: return false
            if (button.style.up !is ControlDrawable || button.isDisabled || !visible(button)) return false
            pressed?.clickListener?.isVisualPressed = false
            pressed = button
            button.clickListener.isVisualPressed = true
            return true
        }
        override fun keyUp(event: InputEvent, keycode: Int): Boolean {
            if (keycode != Input.Keys.ENTER && keycode != Input.Keys.SPACE) return false
            val button = pressed ?: return false
            pressed = null
            button.clickListener.isVisualPressed = false
            if (stage.keyboardFocus === button && !button.isDisabled && visible(button)) {
                button.clickListener.clicked(event, button.width / 2f, button.height / 2f)
            }
            return true
        }
    })
}
