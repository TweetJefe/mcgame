package org.mobachess.render

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.utils.Disposable
import org.mobachess.settings.ClientSetting
import org.mobachess.settings.ClientSettings

/** Единая коррекция яркости после отрисовки любого экрана, включая HUD и заставку. */
class BrightnessRenderer(private val settings: ClientSettings) : Disposable {
    private val batch = SpriteBatch()
    private val pixel = Pixmap(1, 1, Pixmap.Format.RGBA8888).let {
        it.setColor(Color.WHITE); it.fill()
        Texture(it).also { _ -> it.dispose() }
    }

    fun draw() {
        val brightness = settings[ClientSetting.BRIGHTNESS]
        if (brightness == 1f) return
        val width = Gdx.graphics.backBufferWidth
        val height = Gdx.graphics.backBufferHeight
        Gdx.gl.glViewport(0, 0, width, height)
        batch.projectionMatrix.setToOrtho2D(0f, 0f, width.toFloat(), height.toFloat())
        batch.begin()
        if (brightness < 1f) batch.setColor(0f, 0f, 0f, 1f - brightness)
        else batch.setColor(1f, 1f, 1f, (brightness - 1f) * .4f)
        batch.draw(pixel, 0f, 0f, width.toFloat(), height.toFloat())
        batch.end()
    }

    override fun dispose() { batch.dispose(); pixel.dispose() }
}
