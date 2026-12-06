package org.mobachess

import com.badlogic.gdx.Preferences
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.settings.ClientSetting
import org.mobachess.settings.ClientSettings
import java.lang.reflect.Proxy

class ClientSettingsTest {
    private fun preferences(data: MutableMap<String, Any>): Preferences = Proxy.newProxyInstance(
        Preferences::class.java.classLoader, arrayOf(Preferences::class.java)
    ) { proxy, method, args ->
        when (method.name) {
            "getFloat", "getBoolean" -> data[args[0] as String] ?: args[1]
            "putBoolean" -> { data[args[0] as String] = args[1] as Boolean; proxy }
            "putFloat" -> { data[args[0] as String] = args[1] as Float; proxy }
            "flush" -> null
            else -> error("Unexpected preference operation: ${method.name}")
        }
    } as Preferences

    @Test fun pieceTypeBadgesDefaultToEnabledAndSurviveRestartInBothDirections() {
        val storage = preferences(mutableMapOf())
        val initial = ClientSettings(storage)
        assertTrue(initial.showPieceType)
        initial.showPieceType = false
        val restarted = ClientSettings(storage)
        assertFalse(restarted.showPieceType)
        restarted.showPieceType = true
        assertTrue(ClientSettings(storage).showPieceType)
    }

    @Test fun volumeGroupsAreIndependentAndMasterMutesBoth() {
        val settings = ClientSettings(preferences(mutableMapOf()))
        settings[ClientSetting.MASTER] = .5f
        settings[ClientSetting.MUSIC] = .4f
        settings[ClientSetting.EFFECTS] = .8f
        assertEquals(.2f, settings.musicGain, .0001f)
        assertEquals(.4f, settings.effectsGain, .0001f)
        settings[ClientSetting.MASTER] = 0f
        assertEquals(0f, settings.musicGain, 0f)
        assertEquals(0f, settings.effectsGain, 0f)
    }

    @Test fun changesSurviveRecreationAndInvalidValuesAreBounded() {
        val data = mutableMapOf<String, Any>("music" to Float.NaN)
        val storage = preferences(data)
        val settings = ClientSettings(storage)
        assertTrue(settings.musicGain.isFinite())
        settings[ClientSetting.BRIGHTNESS] = 1.25f
        settings[ClientSetting.MUSIC] = .2f
        settings[ClientSetting.EFFECTS] = 2f
        settings[ClientSetting.MASTER] = -.5f
        settings[ClientSetting.BRIGHTNESS] = Float.NaN
        val restored = ClientSettings(storage)
        assertEquals(1.25f, restored[ClientSetting.BRIGHTNESS], 0f)
        assertEquals(.2f, restored[ClientSetting.MUSIC], 0f)
        assertEquals(1f, restored[ClientSetting.EFFECTS], 0f)
        assertEquals(0f, restored[ClientSetting.MASTER], 0f)
    }
}
