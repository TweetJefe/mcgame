package org.mobachess

import org.junit.Assert.*
import org.junit.Test
import org.mobachess.settings.ClientLaunchConfig
import org.mobachess.settings.ClientMode
import java.util.Properties

class ClientLaunchConfigTest {
    @Test fun playtestConfigurationNormalizesServerAndKeepsBotDeepLink() {
        val values = Properties().apply {
            setProperty("mode", "playtest")
            setProperty("backendUrl", "https://test.trycloudflare.com/")
            setProperty("telegramBotUrl", "https://t.me/cursedgrid_test?start=wave-2")
        }
        val config = ClientLaunchConfig.parse(values)
        assertTrue(config.playtest)
        assertEquals("https://test.trycloudflare.com", config.backendUrl)
        assertEquals("https://t.me/cursedgrid_test?start=wave-2", config.telegramBotUrl)
    }

    @Test fun emptyConfigurationKeepsStandardModeAndManualServerSelection() {
        val config = ClientLaunchConfig.parse(Properties())
        assertEquals(ClientMode.STANDARD, config.mode)
        assertNull(config.backendUrl)
        assertNull(config.telegramBotUrl)
    }

    @Test fun invalidSettingsAndCredentialsCannotEnterPublicConfiguration() {
        for ((key, value) in listOf(
            "mode" to "unknown",
            "backendUrl" to "http://remote.example",
            "telegramBotUrl" to "javascript:alert(1)",
            "telegramBotUrl" to "https://user:password@t.me/bot",
            "password" to "private-secret"
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                ClientLaunchConfig.parse(Properties().apply { setProperty(key, value) })
            }
        }
    }
}
