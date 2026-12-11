package org.mobachess.screen

import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import org.mobachess.assets.GameAssets
import org.mobachess.assets.setUiFontScale

internal object DraftActionArt {
    const val BAN = "art/environments/default/text/draft/Ban.png"
    const val PICK = "art/environments/default/text/draft/Pick.png"
    val paths = listOf(BAN, PICK)
}

internal class DraftActionButton(assets: GameAssets) : TextButton("Выбрать", actionInscriptionStyle(assets)) {
    init { label.setUiFontScale(1.35f) }

    fun showBan(ban: Boolean) {
        setText(if (ban) "Запретить" else "Выбрать")
    }
}
