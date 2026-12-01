package org.mobachess.screen

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.assets.AssetManager
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.utils.BufferUtils
import com.badlogic.gdx.utils.Disposable

enum class LoadingVideoFormat(val directory: String, val frameWidth: Int, val frameHeight: Int,
                              val columns: Int, val rows: Int) {
    STANDARD("art/ui/loading", 960, 536, 4, 4),
    UHD("art/ui/loading_4k", 3840, 2160, 2, 2);

    val framesPerPage: Int get() = columns * rows
    val pageCount: Int get() = (180 + framesPerPage - 1) / framesPerPage
    val textureWidth: Int get() = frameWidth * columns
    val textureHeight: Int get() = frameHeight * rows

    companion object {
        fun supportedBy(maximumTextureSize: Int): LoadingVideoFormat =
            if (maximumTextureSize >= UHD.textureWidth && maximumTextureSize >= UHD.textureHeight) UHD else STANDARD
    }
}

/** Текущая и следующая страницы; 4K используется при поддержке больших текстур видеокартой. */
class LoadingVideo(val format: LoadingVideoFormat = detectFormat()) : Disposable {
    private val manager = AssetManager()
    private val queued = mutableSetOf<Int>()
    private var page = 0

    init {
        queue(0)
        queue(1)
        manager.finishLoadingAsset<Texture>(path(0))
    }

    private fun path(index: Int) = "${format.directory}/page-${index.toString().padStart(2, '0')}.jpg"
    private fun queue(index: Int) {
        if (index in 0 until format.pageCount && queued.add(index)) manager.load(path(index), Texture::class.java)
    }

    fun draw(batch: SpriteBatch, seconds: Float) {
        val frame = (seconds * 30f).toInt().coerceIn(0, 179)
        val requested = frame / format.framesPerPage
        queue(requested)
        queue(requested + 1)
        manager.update(3)
        if (manager.isLoaded(path(requested))) {
            page = requested
            queued.filter { it < page && manager.isLoaded(path(it)) }.toList().forEach {
                manager.unload(path(it)); queued.remove(it)
            }
        }
        val texture = manager.get<Texture>(path(page)).apply {
            setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
        }
        val local = if (page == requested) frame % format.framesPerPage else format.framesPerPage - 1
        val region = TextureRegion(texture, local % format.columns * format.frameWidth,
            local / format.columns * format.frameHeight, format.frameWidth, format.frameHeight)
        batch.draw(region, 0f, 0f, 1600f, 900f)
    }

    override fun dispose() = manager.dispose()
    companion object {
        const val DURATION = 6f
        private fun detectFormat(): LoadingVideoFormat {
            val maximum = BufferUtils.newIntBuffer(1)
            Gdx.gl.glGetIntegerv(GL20.GL_MAX_TEXTURE_SIZE, maximum)
            return LoadingVideoFormat.supportedBy(maximum.get(0))
        }
    }
}
