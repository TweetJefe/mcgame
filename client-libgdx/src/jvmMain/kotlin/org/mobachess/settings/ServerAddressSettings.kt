package org.mobachess.settings

import com.badlogic.gdx.Preferences
import java.net.URI
import java.util.Locale

/** Адрес хранится отдельно от защищённого хранилища входа. */
class ServerAddressSettings(private val preferences: Preferences) {
    val address: String get() = preferences.getString("backendUrl", "")

    fun remember(input: String): String {
        val address = normalizeServerAddress(input)
        preferences.putString("backendUrl", address)
        preferences.flush()
        return address
    }
}

fun normalizeServerAddress(input: String): String {
    val text = input.trim()
    require(text.isNotEmpty()) { "Введите адрес сервера." }
    val uri = try { URI(if ("://" in text) text else "https://$text") }
    catch (_: Exception) { throw IllegalArgumentException("Проверьте адрес сервера, например https://example.trycloudflare.com") }
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    val host = uri.host?.lowercase(Locale.ROOT)
    require(!host.isNullOrBlank() && uri.port in -1..65535 && uri.port != 0) {
        "Проверьте имя сервера и порт."
    }
    require(scheme == "https" || (scheme == "http" && host in setOf("localhost", "127.0.0.1", "::1", "[::1]"))) {
        "Для удалённого сервера нужен адрес https://"
    }
    require(uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
        uri.rawPath.orEmpty().trimEnd('/').isEmpty()) {
        "Введите только адрес сервера, без пути, пароля и параметров."
    }
    val port = if (uri.port == -1 || (scheme == "https" && uri.port == 443) ||
        (scheme == "http" && uri.port == 80)) "" else ":${uri.port}"
    return "$scheme://$host$port"
}
