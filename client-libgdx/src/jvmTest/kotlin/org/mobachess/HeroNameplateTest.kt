package org.mobachess

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.ScreenUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.assets.GameAssets
import org.mobachess.assets.HeroNameplateArt
import org.mobachess.assets.MenuFonts
import org.mobachess.presentation.HeroCatalog
import org.mobachess.presentation.HeroGuide
import org.mobachess.screen.HeroModelImage

class HeroNameplateTest {
    @Test fun everySelectableHeroHasANameplateAndAName() {
        val heroes = HeroCatalog().draft.heroes()
        val guide = HeroGuide()
        assertNotNull(javaClass.classLoader.getResource(HeroNameplateArt.PATH))
        assertEquals(heroes.toSet(), HeroNameplateArt.plates.keys)
        heroes.forEach { hero ->
            val title = guide.entry(hero).name
            assertTrue("Нет имени для $hero", title.isNotBlank() && title != hero.name)
        }
    }
}

/** Проверка в настоящем GL-контексте вместе с остальными проверками справки. */
internal fun captureHeroNameplates(assets: GameAssets) {
    val heroes = HeroCatalog().draft.heroes()
    val guide = HeroGuide()
    val columns = 6
    val rows = (heroes.size + columns - 1) / columns
    val size = 480
    val buffer = FrameBuffer(Pixmap.Format.RGBA8888, size * columns, size * rows, false)
    val batch = SpriteBatch()
    val fonts = MenuFonts()
    try {
        buffer.begin()
        ScreenUtils.clear(.89f, .81f, .72f, 1f)
        batch.projectionMatrix = Matrix4().setToOrtho2D(0f, 0f, buffer.width.toFloat(), buffer.height.toFloat())
        batch.begin()
        heroes.forEachIndexed { index, hero ->
            val region = requireNotNull(assets.heroSprite(hero))
            val plate = HeroNameplateArt.plates.getValue(hero)
            assertTrue("Табличка за границами $hero", plate.x >= region.regionX && plate.y >= region.regionY &&
                plate.x + plate.width <= region.regionX + region.regionWidth &&
                plate.y + plate.height <= region.regionY + region.regionHeight)
            val title = guide.entry(hero).name
            assertTrue("Шрифт не поддерживает $title", title.all { fonts.heading.data.getGlyph(it) != null })
            val image = HeroModelImage(assets, hero, title, region, fonts.heading)
            image.setBounds(index % columns * size + 8f, (rows - 1 - index / columns) * size + 8f, size - 16f, size - 16f)
            image.draw(batch, 1f)
        }
        batch.end()
        val capture = Pixmap.createFromFrameBuffer(0, 0, buffer.width, buffer.height)
        val file = Gdx.files.absolute(System.getProperty("mobachess.draftUiCapture") + "/nameplates.png")
        try { PixmapIO.writePNG(file, capture, 6, true) } finally { capture.dispose() }
    } finally {
        buffer.end()
        buffer.dispose()
        batch.dispose()
        fonts.dispose()
    }
}
