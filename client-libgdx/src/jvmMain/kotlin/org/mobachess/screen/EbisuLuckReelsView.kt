package org.mobachess.screen

import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Scaling
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.EbisuLuckAnimation
import org.mobachess.presentation.animation.OnlineAbilityTimeline

internal class EbisuLuckReelsView(assets: GameAssets, surface: (String) -> Drawable, private val reelSize: Float = 58f, private val spacing: Float = 6f) : Table() {
    private val icons = org.mobachess.assets.ItemIconCatalog.files.keys.toList()
    private val drawables = icons.mapNotNull { id ->
        assets.itemIcon(id)?.let { id to TextureRegionDrawable(it) }
    }.toMap()
    private val images = List(3) { column ->
        val reel = Table().apply {
            name = "ebisu-luck-window-$column"
            background = surface("C7AF83")
            pad(4f)
            clip = true
        }
        val pair = List(2) { row ->
            Image().apply {
                name = "ebisu-luck-reel-$column-$row"
                setScaling(Scaling.fit)
                touchable = Touchable.disabled
                reel.addActor(this)
            }
        }
        add(reel).size(reelSize).padLeft(spacing / 2f).padRight(spacing / 2f)
        pair
    }

    init {
        name = "ebisu-luck-reels"
        touchable = Touchable.disabled
        isVisible = false
    }

    fun present(playing: OnlineAbilityTimeline.Playing?) {
        isVisible = playing != null
        if (playing == null) return
        for (column in 0..2) {
            val result = playing.event.effectAttributes["reel_$column"] ?: continue
            val frame = EbisuLuckAnimation.reel(playing.age, column, icons, result)
            val pair = images[column]
            pair[0].drawable = drawables[frame.first]
            val size = reelSize - 8f
            pair[0].setBounds(4f, 4f + frame.offset * size, size, size)
            pair[1].isVisible = frame.second != null
            pair[1].drawable = frame.second?.let(drawables::get)
            pair[1].setBounds(4f, 4f + frame.offset * size - size, size, size)
        }
    }
}
