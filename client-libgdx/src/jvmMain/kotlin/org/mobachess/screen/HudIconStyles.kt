package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable

/** Тот же тёмный кант, золотое выделение и затемнение, что у прежнего HUD. */
object HudIconStyles {
    fun skill(icon: TextureRegion?, pixel: Texture, dimUnavailable: Boolean): ImageButton.ImageButtonStyle {
        val image = icon?.let(::TextureRegionDrawable)
        val border = TextureRegionDrawable(TextureRegion(pixel))
        return ImageButton.ImageButtonStyle().apply {
            up = border.tint(Color(.04f,.04f,.04f,1f))
            disabled = up
            over = border.tint(Color.valueOf("D3B672")); checked = over; down = over
            imageUp = image
            imageDisabled = if(dimUnavailable) image?.tint(Color(.35f,.35f,.35f,1f)) else image
        }
    }
}
