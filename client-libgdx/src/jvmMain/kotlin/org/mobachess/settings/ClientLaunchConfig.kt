package org.mobachess.settings

import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

enum class ClientMode { STANDARD, PLAYTEST }

/** Только публичные параметры сборки. Пароли, ключи и сессии сюда не записываются. */
data class ClientLaunchConfig(
    val mode: ClientMode = ClientMode.STANDARD,
    val backendUrl: String? = null,
    val telegramBotUrl: String? = null,
) {
    val playtest: Boolean get() = mode == ClientMode.PLAYTEST

    val initialBackendUrl: String? get() = backendUrl ?: if (playtest) PLAYTEST_URL else null

    companion object {
        private const val PLAYTEST_URL = "https://api.cursedgrid.com"

        fun load(): ClientLaunchConfig {
            val values = Properties()
            System.getProperty("mobachess.clientConfig")?.let { filename ->
                Files.newBufferedReader(Path.of(filename), Charsets.UTF_8).use(values::load)
            }
            System.getProperty("mobachess.playtest")?.let { enabled ->
                require(enabled in listOf("true", "false")) { "mobachess.playtest must be true or false" }
                values.setProperty("mode", if (enabled == "true") "playtest" else "standard")
            }
            for (key in listOf("backendUrl", "telegramBotUrl")) {
                System.getProperty("mobachess.$key")?.let { values.setProperty(key, it) }
            }
            return parse(values)
        }

        fun parse(values: Properties): ClientLaunchConfig {
            require(values.stringPropertyNames().all { it in setOf("mode", "backendUrl", "telegramBotUrl") }) {
                "Unknown client configuration option"
            }
            val mode = when (values.getProperty("mode", "standard").trim()) {
                "standard" -> ClientMode.STANDARD
                "playtest" -> ClientMode.PLAYTEST
                else -> throw IllegalArgumentException("Client mode must be standard or playtest")
            }
            val backend = values.getProperty("backendUrl")?.trim()?.takeIf(String::isNotEmpty)
                ?.let(::normalizeServerAddress)
            val bot = values.getProperty("telegramBotUrl")?.trim()?.takeIf(String::isNotEmpty)?.also {
                val uri = URI(it)
                require(uri.scheme == "https" && uri.host == "t.me" && uri.userInfo == null &&
                    uri.fragment == null && uri.port == -1 && uri.path.length > 1) {
                    "telegramBotUrl must be an HTTPS t.me link"
                }
            }
            return ClientLaunchConfig(mode, backend, bot)
        }
    }
}
