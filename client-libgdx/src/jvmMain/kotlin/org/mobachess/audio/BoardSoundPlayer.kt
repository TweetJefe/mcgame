package org.mobachess.audio

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.audio.Sound
import com.badlogic.gdx.utils.Disposable
import org.mobachess.settings.ClientSettings

/** Загрузка по требованию; громкость берётся из текущих настроек эффектов. */
class BoardSoundPlayer(
    private val settings: ClientSettings? = null,
    private val loader: (String) -> Sound = { Gdx.audio.newSound(Gdx.files.internal(it)) }
) : Disposable {
    private val sounds = mutableMapOf<BoardSound, Sound>()
    private val unavailable = mutableSetOf<BoardSound>()
    private var disposed = false

    fun play(cue: BoardSound) {
        val gain = settings?.effectsGain ?: .8f
        if (disposed || gain <= 0f || cue in unavailable) return
        try {
            sounds.getOrPut(cue) { loader(cue.path) }.play(gain)
        } catch (failure: RuntimeException) {
            unavailable += cue
            Gdx.app?.error("BoardSoundPlayer", "Не удалось воспроизвести ${cue.path}", failure)
        }
    }

    override fun dispose() {
        if (disposed) return
        disposed = true
        sounds.values.forEach { it.dispose() }
        sounds.clear()
    }
}
