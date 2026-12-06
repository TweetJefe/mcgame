package org.mobachess.screen

import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.utils.Scaling
import org.mobachess.assets.GameAssets
import org.mobachess.assets.SkillKeyArt

/** Накладка на углу иконки; нажатия получает сама кнопка способности. */
internal class SkillKeyBadge(assets: GameAssets, index: Int, slot: Rectangle) :
    Image(SkillKeyArt.region(assets.texture(SkillKeyArt.PATH), index)) {
    init {
        val region = SkillKeyArt.region(assets.texture(SkillKeyArt.PATH), index)
        val scale = 14f / SkillKeyArt.CAP_HEIGHT
        val width = region.regionWidth * scale
        val height = region.regionHeight * scale
        name = "hud-skill-key-${if(index == 0) "Q" else "W"}"
        touchable = Touchable.disabled
        setScaling(Scaling.fit)
        setBounds(slot.x - 2f, slot.y + slot.height + 2f - height, width, height)
    }
}
