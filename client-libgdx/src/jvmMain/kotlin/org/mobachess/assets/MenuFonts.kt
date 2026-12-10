package org.mobachess.assets

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.utils.Disposable

/** Шрифты брендбука принадлежат меню и не меняют типографику игровых экранов. */
class MenuFonts : Disposable {
    private val chars = FreeTypeFontGenerator.DEFAULT_CHARS +
        (0x400..0x45f).map(Int::toChar).joinToString("") + "–—…•→›"
    private fun font(path: String, size: Int): BitmapFont {
        val generator = FreeTypeFontGenerator(Gdx.files.internal("fonts/brand/$path"))
        return try { UiFonts.generate(generator, size, chars) } finally { generator.dispose() }
    }
    val display = font("Literata-SemiBold.ttf", 46)
    val heading = font("GolosText-SemiBold.ttf", 26)
    val control = font("GolosText-SemiBold.ttf", 24)
    val body = font("GolosText-Regular.ttf", 18)
    override fun dispose() { display.dispose(); heading.dispose(); control.dispose(); body.dispose() }
}
