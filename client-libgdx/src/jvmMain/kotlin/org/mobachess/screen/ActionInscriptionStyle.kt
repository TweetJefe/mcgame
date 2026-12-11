package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import org.mobachess.assets.GameAssets

/** Надписи действий используют тот же кириллический шрифт, что и остальной интерфейс. */
internal fun actionInscriptionStyle(assets: GameAssets) = TextButton.TextButtonStyle().apply {
    font = assets.font
    fontColor = Color.valueOf("E5C88B")
    overFontColor = Color.valueOf("FFF0CB")
    downFontColor = Color.valueOf("B59B66")
    disabledFontColor = Color(.5f, .46f, .38f, .65f)
    pressedOffsetY = -4f
}
