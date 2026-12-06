package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.viewport.FitViewport
import org.mobachess.assets.UiFonts
import org.mobachess.assets.setUiFontScale
import kotlin.math.abs

/** Скрытая GL-проверка масштаба, кириллицы и настоящих Scene2D-виджетов: :client-libgdx:fontUiSmoke. */
object FontUiSmoke {
    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            override fun create() {
                try { checkFonts() } catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Font quality smoke")
            setWindowedMode(960, 540)
            setInitialVisible(false)
            setPauseWhenLostFocus(false)
            setPauseWhenMinimized(false)
            disableAudio(true)
        })
        failure?.let { throw it }
    }

    private fun checkFonts() {
        val generator = FreeTypeFontGenerator(Gdx.files.internal("fonts/NotoSans-Regular.ttf"))
        val chars = FreeTypeFontGenerator.DEFAULT_CHARS + (0x400..0x45f).map(Int::toChar).joinToString("") + "→•—∞"
        val old = generator.generateFont(FreeTypeFontGenerator.FreeTypeFontParameter().apply { size = 22; characters = chars })
        val oldSmall = generator.generateFont(FreeTypeFontGenerator.FreeTypeFontParameter().apply { size = 15; characters = chars })
        val current = UiFonts.generate(generator, 22, chars)
        val currentSmall = UiFonts.generate(generator, 15, chars)
        generator.dispose()
        val pixmap = Pixmap(1, 1, Pixmap.Format.RGBA8888).apply { setColor(Color.WHITE); fill() }
        val pixel = Texture(pixmap)
        pixmap.dispose()
        try {
            for ((before, after) in listOf(old to current, oldSmall to currentSmall)) {
                check(!after.usesIntegerPositions())
                check(after.regions.all { it.texture.magFilter == Texture.TextureFilter.Linear })
                check(after.data.hasGlyph('Ж') && after.data.hasGlyph('ё')) { "Отсутствует кириллица" }
                for (char in chars) check(before.data.hasGlyph(char) == after.data.hasGlyph(char)) { "Изменился набор символов: $char" }
                check(abs(before.lineHeight - after.lineHeight) <= 2f) { "Изменилась высота строки" }
                val sample = "Проверка кириллицы: герой применяет способность"
                val widthBefore = GlyphLayout(before, sample).width
                val widthAfter = GlyphLayout(after, sample).width
                check(abs(widthBefore - widthAfter) / widthBefore < .1f) { "Изменился логический размер текста: $widthBefore → $widthAfter" }
                val normal = Label(sample, Label.LabelStyle(after, Color.WHITE))
                val heading = Label(sample, Label.LabelStyle(after, Color.WHITE)).apply { setUiFontScale(1.5f) }
                check(abs(heading.prefWidth / normal.prefWidth - 1.5f) < .01f) { "Scene2D повторно увеличивает атлас" }
                check(abs(after.data.scaleX - UiFonts.BASE_SCALE) < .0001f) { "Label не восстановил масштаб общего шрифта" }
            }
            for ((width, height) in listOf(1600 to 900, 2560 to 1440, 3840 to 2160)) {
                val stage = Stage(FitViewport(1600f, 900f))
                val buffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
                try {
                    val root = Table().apply { setFillParent(true); pad(70f); defaults().top().left() }
                    stage.addActor(root)
                    fun panel(font: BitmapFont, small: BitmapFont, improved: Boolean): Table = Table().apply {
                        defaults().left().padBottom(26f)
                        fun line(text: String, scale: Float = 1f, compact: Boolean = false) {
                            add(Label(text, Label.LabelStyle(if (compact) small else font, Color.WHITE)).apply {
                                if (improved) setUiFontScale(scale) else setFontScale(scale)
                            }).row()
                        }
                        line(if (improved) "СТАЛО · 4× + сглаживание" else "БЫЛО · 15/22 px + Nearest", 1.1f)
                        line("Способности героя", 1.65f)
                        line("Зевс применяет молнию → цель", 1f)
                        line("Перезарядка: 3 хода • Ульта: ∞", compact = true)
                        line("Подсказка: выберите фигуру", .78f, true)
                        line("a  b  c  d  e  f  g  h   1 2 3 4 5 6 7 8", .85f, true)
                        val background = TextureRegionDrawable(TextureRegion(pixel)).tint(Color.valueOf("283039"))
                        add(TextButton("Применить способность", TextButton.TextButtonStyle().apply {
                            this.font = font; fontColor = Color.WHITE; up = background
                        }).apply {
                            if (improved) label.setUiFontScale(.84f) else label.setFontScale(.84f)
                        }).width(500f).height(60f).row()
                        add(TextField("Игрок: Ёжик / Player", TextField.TextFieldStyle().apply {
                            this.font = font; fontColor = Color.WHITE; this.background = background
                            cursor = TextureRegionDrawable(TextureRegion(pixel))
                            selection = background
                        })).width(500f).height(60f).row()
                        line("$width × $height", .9f)
                    }
                    root.add(panel(old, oldSmall, false)).width(700f).expandY()
                    root.add(panel(current, currentSmall, true)).width(700f).expandY()
                    buffer.begin()
                    try {
                        stage.viewport.update(width, height, true)
                        Gdx.gl.glClearColor(.025f, .035f, .045f, 1f)
                        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
                        stage.act(0f); stage.draw()
                        val image = Pixmap.createFromFrameBuffer(0, 0, width, height)
                        try { PixmapIO.writePNG(Gdx.files.local("build/reports/font-ui/compare-$height.png"), image, 6, true) }
                        finally { image.dispose() }
                        // Настоящие Label, TextButton и TextField выше проходят layout/draw при каждом разрешении.
                        check(current.data.scaleX == UiFonts.BASE_SCALE)
                        println("FONT_UI_OK $width x $height")
                    } finally { buffer.end() }
                } finally { stage.dispose(); buffer.dispose() }
            }
        } finally {
            old.dispose(); oldSmall.dispose(); current.dispose(); currentSmall.dispose(); pixel.dispose()
        }
    }
}
