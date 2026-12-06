package org.mobachess

import com.badlogic.gdx.Preferences
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.settings.ServerAddressSettings
import org.mobachess.settings.normalizeServerAddress

class ServerAddressSettingsTest {
    @Test fun pastedAddressesAreCanonical() {
        assertEquals("https://example.trycloudflare.com", normalizeServerAddress("  EXAMPLE.trycloudflare.com/  "))
        assertEquals("https://example.com", normalizeServerAddress("https://example.com:443/"))
        assertEquals("https://localhost:8443", normalizeServerAddress("https://localhost:8443"))
        assertEquals("http://127.0.0.1:8000", normalizeServerAddress("http://127.0.0.1:8000"))
        assertEquals("https://[::1]:8443", normalizeServerAddress("https://[::1]:8443/"))
    }

    @Test fun unsafeOrMalformedAddressesAreRejected() {
        listOf("", "http://example.com", "wss://example.com/ws", "https:///", "https://user:pass@example.com",
            "https://example.com?token=secret", "https://example.com/#fragment", "https://example.com/ws",
            "https://example.com:0", "https://example.com:70000", "not a host", "https://example.com:-1").forEach {
            assertThrows(it, IllegalArgumentException::class.java) { normalizeServerAddress(it) }
        }
    }

    @Test fun newAddressSurvivesRestartAndInvalidInputDoesNotReplaceIt() {
        val values = mutableMapOf<String, String>()
        val preferences = Proxy.newProxyInstance(Preferences::class.java.classLoader, arrayOf(Preferences::class.java)) { proxy, method, args ->
            when (method.name) {
                "getString" -> values[args[0]] ?: args[1]
                "putString" -> { values[args[0] as String] = args[1] as String; proxy }
                "flush" -> null
                else -> error("Unexpected preference operation: ${method.name}")
            }
        } as Preferences
        val settings = ServerAddressSettings(preferences)
        assertEquals("", settings.address)
        settings.remember("first.trycloudflare.com")
        assertEquals("https://first.trycloudflare.com", ServerAddressSettings(preferences).address)
        assertThrows(IllegalArgumentException::class.java) { settings.remember("http://remote.example.com") }
        assertEquals("https://first.trycloudflare.com", settings.address)
        settings.remember("second.trycloudflare.com/")
        assertEquals("https://second.trycloudflare.com", ServerAddressSettings(preferences).address)
        assertEquals(setOf("backendUrl"), values.keys)
    }
}
