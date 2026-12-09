package org.mobachess.screen.menu

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.Align

/** Подсветка и нажатие не меняют размер области ввода. */
class BrandMenuButton(text: String, style: TextButtonStyle,
    private val decoration: MenuDecoration, private val action: () -> Unit) : TextButton(text,style) {
    var highlight = false
    init {
        label.setAlignment(Align.left)
        setProgrammaticChangeEvents(false)
        addListener(object: InputListener() {
            override fun enter(event: InputEvent?, x: Float, y: Float, pointer: Int, fromActor: com.badlogic.gdx.scenes.scene2d.Actor?) {
                if(pointer == -1) stage?.keyboardFocus=this@BrandMenuButton
            }
        })
        addListener(object: ClickListener() {
            override fun clicked(event: InputEvent?, x: Float, y: Float) { activate() }
        })
    }
    fun activate() { if(!isDisabled) action() }
    override fun draw(batch: Batch, parentAlpha: Float) {
        val active = !isDisabled && (isOver || highlight || stage?.keyboardFocus === this)
        val saved=batch.packedColor
        if(active) {
            decoration.selection(batch,x,y,width,height,isPressed)
            decoration.frame(batch,x,y,width,height,if(isPressed) 1f else .8f)
            decoration.diamond(batch,x+42f,y+height/2,7f,MenuDecoration.IVORY)
            decoration.fill(batch,MenuDecoration.IVORY,x+40f,y+height/2-2f,4f,4f)
        } else decoration.divider(batch,x+22f,y-2f,width-108f,.5f)
        val inset=if(active) 78f else 64f
        if(padLeft != inset) { padLeft(inset); invalidate() }
        style.fontColor=if(active) MenuDecoration.CORAL else MenuDecoration.IVORY
        batch.packedColor=saved
        super.draw(batch,parentAlpha)
    }
}
