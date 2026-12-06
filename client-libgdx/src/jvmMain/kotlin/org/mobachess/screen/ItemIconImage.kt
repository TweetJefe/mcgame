package org.mobachess.screen

import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.utils.Scaling
import org.mobachess.assets.GameAssets

internal fun GameAssets.itemImage(itemId: String, actorName: String): Image? =
    itemIcon(itemId)?.let { region ->
        Image(region).apply {
            name = actorName
            setScaling(Scaling.fit)
            touchable = Touchable.disabled
        }
    }
