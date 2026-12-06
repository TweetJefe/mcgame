package org.mobachess.audio

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.audio.Music
import com.badlogic.gdx.utils.Disposable
import org.mobachess.settings.ClientSettings

/** Один поток музыки на всё приложение, без перезапуска при смене экранов. */
class BackgroundMusic(private val settings: ClientSettings) : Disposable {
    private var music: Music? = null

    fun start() {
        if (music != null) return
        try {
            music = Gdx.audio.newMusic(Gdx.files.internal(PATH)).apply {
                isLooping = true
                volume = settings.musicGain
                play()
            }
        } catch (failure: RuntimeException) {
            Gdx.app.error("Music", "Не удалось воспроизвести фоновую тему", failure)
        }
    }

    fun update() { music?.volume = settings.musicGain }
    fun pause() { music?.pause() }
    fun resume() { music?.play() }
    override fun dispose() { music?.dispose(); music = null }

    companion object { const val PATH = "art/sound/main_theme.ogg" }
}
