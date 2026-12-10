package org.mobachess

import com.badlogic.gdx.Preferences
import com.badlogic.gdx.audio.Sound
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.audio.BoardSound
import org.mobachess.audio.BoardSoundPlayer
import org.mobachess.settings.ClientSetting
import org.mobachess.settings.ClientSettings
import java.lang.reflect.Proxy

class BoardSoundPlayerTest {
    @Test fun cachesAudioHonorsLiveVolumeAndDisposesOnce() {
        val values = mutableMapOf<String, Any>()
        val prefs = Proxy.newProxyInstance(Preferences::class.java.classLoader, arrayOf(Preferences::class.java)) { proxy, method, args ->
            when (method.name) {
                "getFloat", "getBoolean" -> values[args[0]] ?: args[1]
                "putFloat" -> { values[args[0] as String] = args[1]; proxy }
                "flush" -> null
                else -> error(method.name)
            }
        } as Preferences
        val settings = ClientSettings(prefs)
        var loads = 0
        var disposals = 0
        val gains = mutableListOf<Float>()
        val sound = Proxy.newProxyInstance(Sound::class.java.classLoader, arrayOf(Sound::class.java)) { _, method, args ->
            when (method.name) {
                "play" -> { gains += args[0] as Float; 1L }
                "dispose" -> { disposals++; null }
                else -> error(method.name)
            }
        } as Sound
        val player = BoardSoundPlayer(settings) { loads++; sound }
        settings[ClientSetting.MASTER] = 0f
        player.play(BoardSound.MOVE)
        assertEquals(0, loads)
        settings[ClientSetting.MASTER] = .5f
        settings[ClientSetting.EFFECTS] = .4f
        player.play(BoardSound.MOVE)
        settings[ClientSetting.EFFECTS] = .8f
        player.play(BoardSound.MOVE)
        assertEquals(listOf(.2f, .4f), gains)
        assertEquals(1, loads)
        player.dispose()
        player.dispose()
        player.play(BoardSound.MOVE)
        assertEquals(1, disposals)
        assertEquals(2, gains.size)
    }

    @Test fun missingAudioDoesNotBreakMovesOrRetryEveryFrame() {
        var attempts = 0
        val player = BoardSoundPlayer { attempts++; throw IllegalStateException("missing") }
        repeat(3) { player.play(BoardSound.CHECK) }
        assertEquals(1, attempts)
        player.dispose()
    }
}
