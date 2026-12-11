package org.mobachess.screen

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import org.mobachess.assets.GameAssets
import org.mobachess.assets.setUiFontScale

/** Надпись без рамки, с обратной связью при наведении и нажатии. */
internal class MatchEndTurnButton(assets: GameAssets, private val action: () -> Unit) :
    TextButton("Конец хода", actionInscriptionStyle(assets)) {
    init {
        name = "online-end-turn"
        label.setUiFontScale(1.6f)
        setProgrammaticChangeEvents(false)
        addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) { activate() }
        })
    }

    fun activate() {
        if (!isDisabled) action()
    }
}
