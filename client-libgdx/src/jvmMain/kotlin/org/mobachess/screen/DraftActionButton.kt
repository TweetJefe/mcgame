package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Scaling
import org.mobachess.assets.GameAssets

internal object DraftActionArt {
    const val BAN = "art/environments/default/text/draft/Ban.png"
    const val PICK = "art/environments/default/text/draft/Pick.png"
    val paths = listOf(BAN, PICK)
}

internal class DraftActionButton(assets: GameAssets) : ImageButton(ImageButtonStyle()) {
    // Crop the transparent canvas so both inscriptions share the same visible area.
    private val banStyle = inscription(assets, DraftActionArt.BAN, 522, 118, 749, 360)
    private val pickStyle = inscription(assets, DraftActionArt.PICK, 517, 94, 832, 390)

    init {
        image.setScaling(Scaling.fit)
        imageCell.grow()
        showBan(false)
    }

    fun showBan(ban: Boolean) {
        style = if (ban) banStyle else pickStyle
    }

    private fun inscription(assets: GameAssets, path: String, x: Int, y: Int, width: Int, height: Int): ImageButtonStyle {
        val art = TextureRegionDrawable(TextureRegion(assets.texture(path), x, y, width, height))
        return ImageButtonStyle().apply {
            imageUp = art
            imageOver = art.tint(Color(1f, .94f, .8f, 1f))
            imageDown = art.tint(Color(.75f, .68f, .55f, 1f))
            imageDisabled = art.tint(Color(.5f, .5f, .5f, .65f))
            pressedOffsetY = -4f
        }
    }
}
