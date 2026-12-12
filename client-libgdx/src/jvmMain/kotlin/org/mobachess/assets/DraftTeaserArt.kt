package org.mobachess.assets

import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureRegion

/** Декорация свободной рамки; не входит в каталог героев и правила драфта. */
object DraftTeaserArt {
    const val PATH = "art/ui/draft/krampus_teaser.png"

    fun poster(texture: Texture): TextureRegion = TextureRegion(texture)
}
