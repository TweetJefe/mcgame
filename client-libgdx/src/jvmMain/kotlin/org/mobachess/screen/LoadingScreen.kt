package org.mobachess.screen

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.ScreenAdapter
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.utils.viewport.FitViewport
import org.mobachess.assets.GameAssets

/** Ролик играет, пока AssetManager порциями готовит графику игры на потоке рендера. */
class LoadingScreen(private val onReady: (GameAssets) -> Unit) : ScreenAdapter() {
    private val video = LoadingVideo()
    private val batch = SpriteBatch()
    private val viewport = FitViewport(1600f, 900f)
    private var assets: GameAssets? = null
    private var elapsed = 0f
    private var transferred = false

    override fun show() { Gdx.input.inputProcessor = null }
    override fun render(delta: Float) {
        elapsed += delta.coerceAtLeast(0f)
        val ready = assets?.updateLoading() ?: false
        viewport.apply()
        Gdx.gl.glClearColor(0f, 0f, 0f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        batch.projectionMatrix = viewport.camera.combined
        batch.begin()
        video.draw(batch, elapsed)
        batch.end()
        if (assets == null) assets = GameAssets(loadImmediately = false)
        if (ready && elapsed >= LoadingVideo.DURATION && !transferred) {
            transferred = true
            onReady(assets!!)
        }
    }
    override fun resize(width: Int, height: Int) = viewport.update(width, height, true)
    override fun dispose() {
        video.dispose(); batch.dispose()
        if (!transferred) assets?.dispose()
    }
}
