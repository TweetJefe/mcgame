package org.mobachess.settings

import com.badlogic.gdx.Preferences

enum class ClientSetting(val key: String, val initial: Float, val minimum: Float = 0f, val maximum: Float = 1f) {
    MASTER("master", .8f), EFFECTS("effects", 1f), MUSIC("music", .65f), BRIGHTNESS("brightness", 1f, .5f, 1.5f)
}

/** Пользовательские настройки независимы от партии, экрана и устройств воспроизведения. */
class ClientSettings(private val preferences: Preferences) {
    private val values = ClientSetting.entries.associateWith { setting ->
        preferences.getFloat(setting.key, setting.initial).takeIf { it.isFinite() }
            ?.coerceIn(setting.minimum, setting.maximum) ?: setting.initial
    }.toMutableMap()

    operator fun get(setting: ClientSetting): Float = values.getValue(setting)

    operator fun set(setting: ClientSetting, value: Float) {
        if (!value.isFinite()) return
        val bounded = value.coerceIn(setting.minimum, setting.maximum)
        if (values[setting] == bounded) return
        values[setting] = bounded
        preferences.putFloat(setting.key, bounded)
        preferences.flush()
    }

    var showPieceType: Boolean = preferences.getBoolean("showPieceType", true)
        set(value) {
            if (field == value) return
            field = value
            preferences.putBoolean("showPieceType", value)
            preferences.flush()
        }

    val musicGain: Float get() = this[ClientSetting.MASTER] * this[ClientSetting.MUSIC]
    val effectsGain: Float get() = this[ClientSetting.MASTER] * this[ClientSetting.EFFECTS]
}
