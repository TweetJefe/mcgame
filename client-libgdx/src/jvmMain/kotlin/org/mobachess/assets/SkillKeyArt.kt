package org.mobachess.assets

import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureRegion

/** Две отдельные буквы из пользовательского атласа, без прозрачных полей вокруг них. */
object SkillKeyArt {
    const val PATH = "art/environments/default/hud/icons/qw_skills.png"
    const val CAP_HEIGHT = 228f

    fun region(texture: Texture, index: Int): TextureRegion = when (index) {
        0 -> TextureRegion(texture, 363, 253, 233, 266)
        1 -> TextureRegion(texture, 699, 254, 333, 228)
        else -> throw IllegalArgumentException("Only the first skill and ultimate have key badges")
    }
}
