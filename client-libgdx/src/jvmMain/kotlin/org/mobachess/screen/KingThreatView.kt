package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.KingThreatNotice

/** Уведомление остаётся видимым до нового подтверждённого состояния и не забирает ввод. */
class KingThreatView(assets: GameAssets) : Table() {
    private val text = Label("", Label.LabelStyle(assets.font, Color.valueOf("FFE5D9"))).apply {
        name = "king-threat-text"
        setAlignment(Align.center)
    }
    init {
        name = "king-threat-notice"
        touchable = Touchable.disabled
        background = TextureRegionDrawable(TextureRegion(assets.pixel)).tint(Color.valueOf("6E2025F2"))
        setBounds(530f, 838f, 540f, 46f)
        add(text).expand().fill().pad(8f)
        isVisible = false
    }
    fun refresh(notice: KingThreatNotice?) {
        isVisible = notice != null
        text.setText(notice?.text ?: "")
    }
}
