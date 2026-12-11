package org.mobachess.screen.menu

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.Align

/** Подсветка и нажатие не меняют размер области ввода. */
class BrandMenuButton(text: String, style: TextButtonStyle,
    private val decoration: MenuDecoration, private val action: () -> Unit,
    detailStyle: Label.LabelStyle? = null) : TextButton(text,style) {
    var highlight = false
    var searchActivity = false
    var matched = false
    private var activityTime = 0f
    private val detailLabel = detailStyle?.let { Label("", it).apply {
        name = "play-search-detail"
        setEllipsis(true)
        isVisible = false
    } }
    var detailText: String = ""
        set(value) {
            if (field == value) return
            field = value
            detailLabel?.setText(value)
            detailLabel?.isVisible = value.isNotEmpty()
            padBottom(if (value.isEmpty()) 0f else 22f)
            invalidate()
        }
    init {
        label.setAlignment(Align.left)
        detailLabel?.let(::addActor)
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
    override fun act(delta: Float) {
        super.act(delta)
        if (searchActivity) activityTime = (activityTime + delta) % 2.8f
    }
    override fun draw(batch: Batch, parentAlpha: Float) {
        val active = !isDisabled && (isOver || highlight || searchActivity || matched || stage?.keyboardFocus === this)
        val pulse = if (searchActivity) kotlin.math.sin(activityTime * Math.PI.toFloat() * 2f / 2.8f) else 0f
        val saved=batch.packedColor
        if(active) {
            decoration.selection(batch,x,y,width,height,isPressed)
            decoration.frame(batch,x,y,width,height,if(isPressed || matched) 1f else .7f + pulse * .14f)
            decoration.diamond(batch,x+42f,y+height/2,7f + pulse * .7f,MenuDecoration.IVORY)
            decoration.fill(batch,MenuDecoration.IVORY,x+40f,y+height/2-2f,4f,4f)
        } else decoration.divider(batch,x+22f,y-2f,width-108f,.5f)
        val inset=if(active) 78f else 64f
        if(padLeft != inset) { padLeft(inset); invalidate() }
        detailLabel?.setBounds(inset, 2f, width-inset-12f, 22f)
        style.fontColor=if(active) MenuDecoration.CORAL else MenuDecoration.IVORY
        batch.packedColor=saved
        super.draw(batch,parentAlpha)
    }
}
