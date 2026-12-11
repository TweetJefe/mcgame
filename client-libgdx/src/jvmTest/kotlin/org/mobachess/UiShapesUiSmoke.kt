package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.graphics.glutils.HdpiMode
import com.badlogic.gdx.graphics.glutils.HdpiUtils
import com.badlogic.gdx.math.Matrix4
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.screen.menu.ControlAppearance

/** Проверка покрытия реального GL-края, tint и изоляции shader от последующих текстур. */
object UiShapesUiSmoke {
    private fun capture(assets: GameAssets, scale: Int) {
        val buffer = FrameBuffer(Pixmap.Format.RGBA8888, 640 * scale, 180 * scale, false)
        val batch = SpriteBatch()
        try {
            HdpiUtils.setMode(HdpiMode.Pixels)
            buffer.begin()
            Gdx.gl.glClearColor(0f, 0f, 0f, 0f)
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
            batch.projectionMatrix = Matrix4().setToOrtho2D(0f, 0f, 640f, 180f)
            batch.setBlendFunctionSeparate(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA)
            val previousShader = batch.shader
            val tint = Color(.4f, .6f, .8f, 1f)
            batch.begin()
            batch.color = Color.WHITE
            assets.uiShapes.draw(batch) {
                assets.uiShapes.circle(batch, 60.3f, 90.3f, 36f)
                assets.uiShapes.chamfer(batch, 125.3f, 54.3f, 110f, 72f, 16f)
                assets.uiShapes.rectangle(batch, 265.3f, 54.3f, 100f, 72f)
            }
            assertSame(previousShader, batch.shader)
            assertEquals(Color.WHITE.toFloatBits(), batch.packedColor, 0f)
            batch.color = tint
            val savedColor = batch.packedColor
            ControlAppearance(assets).cardStyle().up.draw(batch, 400f, 54f, 110f, 72f)
            assertSame(previousShader, batch.shader)
            assertEquals(savedColor, batch.packedColor, 0f)
            batch.setColor(tint.r, tint.g, tint.b, .75f)
            assets.uiShapes.draw(batch) { assets.uiShapes.rectangle(batch, 400f, 145f, 110f, 20f) }
            // После UI-шейдера обычная текстура не получает маску предыдущего контура.
            batch.setColor(1f, 0f, 0f, 1f)
            batch.draw(assets.pixel, 550f, 70f, 50f, 40f)
            batch.end()
            assertEquals(GL20.GL_SRC_ALPHA, batch.blendSrcFunc)
            assertEquals(GL20.GL_ONE_MINUS_SRC_ALPHA, batch.blendDstFunc)
            assertEquals(GL20.GL_ONE, batch.blendSrcFuncAlpha)
            assertEquals(GL20.GL_ONE_MINUS_SRC_ALPHA, batch.blendDstFuncAlpha)
            val image = Pixmap.createFromFrameBuffer(0, 0, buffer.width, buffer.height)
            try {
                for ((name, range) in listOf("circle" to 20..100, "chamfer" to 120..240, "rectangle" to 260..370)) {
                    val alphas = mutableSetOf<Int>()
                    for (x in range.first * scale until range.last * scale) for (y in 45 * scale until 135 * scale) {
                        val alpha = image.getPixel(x, y) and 255
                        if (alpha in 1..254) alphas.add(alpha)
                    }
                    assertTrue("$name at ${scale}x must have intermediate edge alpha: $alphas", alphas.size >= 2)
                    println("UI_SHAPE_ALPHA ${scale}x $name levels=${alphas.size} range=${alphas.minOrNull()}..${alphas.maxOrNull()}")
                }
                val actual = Color(image.getPixel(455 * scale, 90 * scale))
                val cream = Color.valueOf("E8D9C1")
                assertEquals(cream.r * tint.r, actual.r / actual.a, .02f)
                assertEquals(cream.g * tint.g, actual.g / actual.a, .02f)
                assertEquals(cream.b * tint.b, actual.b / actual.a, .02f)
                assertEquals(tint.a, actual.a, .01f)
                val translucent = Color(image.getPixel(455 * scale, 155 * scale))
                assertEquals(.75f, translucent.a, .01f)
                assertEquals(tint.r, translucent.r / translucent.a, .02f)
                assertEquals(tint.g, translucent.g / translucent.a, .02f)
                assertEquals(tint.b, translucent.b / translucent.a, .02f)
                assertEquals(Color.RED.toIntBits(), image.getPixel(575 * scale, 90 * scale))
                PixmapIO.writePNG(Gdx.files.absolute("build/reports/ui-shapes/shapes-${scale}x.png"), image, 6, true)
            } finally { image.dispose() }
            // Даже исключение внутри области UI не оставляет shader или цвет у вызывающего Batch.
            batch.begin()
            batch.color = tint
            val saved = batch.packedColor
            try {
                assets.uiShapes.draw(batch) { batch.color = Color.BLUE; error("expected") }
                fail("Expected exception")
            } catch (expected: IllegalStateException) {
                assertEquals("expected", expected.message)
            }
            assertSame(previousShader, batch.shader)
            assertEquals(saved, batch.packedColor, 0f)
            batch.end()
        } finally {
            buffer.end()
            batch.dispose()
            buffer.dispose()
            HdpiUtils.setMode(HdpiMode.Logical)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            override fun create() { assets = GameAssets(false) }
            override fun render() {
                try { capture(assets, 1); capture(assets, 2); capture(assets, 4) }
                catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Cursed Grid UI shape AA smoke"); setWindowedMode(640, 180); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("UI_SHAPES_OK: fractional alpha at 1x/2x/4x, RGB tint, opacity, shader/color/blend restoration and ordinary texture after UI")
    }
}
