package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Scaling
import org.mobachess.assets.GameAssets
import org.mobachess.assets.MatchHudArt

/** Надпись без рамки, с обратной связью при наведении и нажатии. */
internal class MatchEndTurnButton(assets: GameAssets, action: () -> Unit) : ImageButton(ImageButtonStyle()) {
    init {
        name = "online-end-turn"
        val art = TextureRegionDrawable(assets.uiSprite(MatchHudArt.END_TURN))
        style = ImageButtonStyle().apply {
            imageUp = art
            imageOver = art.tint(Color(1f, .94f, .8f, 1f))
            imageDown = art.tint(Color(.75f, .68f, .55f, 1f))
            imageDisabled = art.tint(Color(.5f, .5f, .5f, .65f))
            pressedOffsetY = -4f
        }
        image.setScaling(Scaling.fit)
        imageCell.grow()
        setProgrammaticChangeEvents(false)
        addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) {
                if (!isDisabled) action()
            }
        })
    }
}
