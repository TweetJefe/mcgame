package org.mobachess.assets

import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.scenes.scene2d.ui.Label

/** Запас разрешения для 1440p/4K и увеличенных заголовков при прежнем размере UI 1600×900. */
object UiFonts {
    private const val RASTER_SCALE = 4
    const val BASE_SCALE = 1f / RASTER_SCALE

    fun generate(generator: FreeTypeFontGenerator, size: Int, characters: String): BitmapFont =
        generator.generateFont(FreeTypeFontGenerator.FreeTypeFontParameter().apply {
            this.size = size * RASTER_SCALE
            this.characters = characters
            genMipMaps = true
            minFilter = Texture.TextureFilter.MipMapLinearLinear
            magFilter = Texture.TextureFilter.Linear
        }).apply {
            data.setScale(BASE_SCALE)
            setUseIntegerPositions(false)
        }
}

/** Scene2D задаёт абсолютный масштаб атласа, поэтому учитываем его повышенное разрешение. */
fun Label.setUiFontScale(scale: Float) = setFontScale(scale * UiFonts.BASE_SCALE)
