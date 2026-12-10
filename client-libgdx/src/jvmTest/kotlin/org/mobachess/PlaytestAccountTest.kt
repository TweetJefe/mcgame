package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.session.account.AccountSession
import org.mobachess.session.account.SecureSessionStore
import org.mobachess.transport.platform.PlatformAccountApi
import org.mobachess.transport.platform.PlatformHttpTransport
import org.mobachess.transport.platform.PlatformResponse
import java.net.URI
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

class PlaytestAccountTest {
    private class Wire : PlatformHttpTransport {
        val bodies = CopyOnWriteArrayList<Pair<URI, String?>>()
        val replies = CopyOnWriteArrayList<CompletableFuture<PlatformResponse>>()
        override fun request(method: String, uri: URI, bearer: String?, body: String?): CompletableFuture<PlatformResponse> =
            CompletableFuture<PlatformResponse>().also { bodies.add(uri to body); replies.add(it) }
    }

    private class Store : SecureSessionStore {
        var saved: String? = null
        override fun read() = saved
        override fun write(refreshToken: String) { saved = refreshToken }
        override fun clear() { saved = null }
    }

    private val now = Instant.parse("2026-12-10T12:00:00Z")
    private val tokens = """{"access_token":"access","refresh_token":"${"r".repeat(43)}","expires_in":900,
        "refresh_expires_at":"2026-12-12T12:00:00Z","session_id":"session","player_id":"tester","username":"pt_tester","auth_method":"playtest"}"""

    @Test fun failedActivationReusesAttemptAndSuccessfulSignInPersistsNormalSession() {
        val wire = Wire()
        val store = Store()
        AccountSession(PlatformAccountApi("http://127.0.0.1:8000", wire) { now }, { it() }, { now }, { store }).use { account ->
            val code = "CG" + "A".repeat(32)
            val first = account.playtest(code)
            awaitCalls(wire, 1)
            wire.replies[0].completeExceptionally(IllegalStateException("lost answer"))
            assertThrows(Exception::class.java) { first.get(2, TimeUnit.SECONDS) }
            val retry = account.playtest(code.lowercase())
            awaitCalls(wire, 2)
            val a = JsonReader().parse(wire.bodies[0].second)
            val b = JsonReader().parse(wire.bodies[1].second)
            assertEquals("/v1/auth/playtest", wire.bodies[1].first.path)
            assertEquals(a.getString("attempt_secret"), b.getString("attempt_secret"))
            assertTrue(Regex("[A-Za-z0-9_-]{43}").matches(a.getString("attempt_secret")))
            wire.replies[1].complete(PlatformResponse(200, tokens))
            assertEquals("tester", retry.get(2, TimeUnit.SECONDS).playerId)
            assertEquals("playtest", account.identity!!.authMethod)
            assertEquals("r".repeat(43), store.saved)
            assertFalse(account.state.toString().contains(code))
        }
    }

    @Test fun differentCodeUsesDifferentAttemptAndConsumedCodeExplainsRecovery() {
        val wire = Wire()
        AccountSession(PlatformAccountApi("http://127.0.0.1:8000", wire) { now }, { it() }) { now }.use { account ->
            val first = account.playtest("CG" + "A".repeat(32))
            wire.replies[0].complete(PlatformResponse(409, """{"detail":"code_already_used"}"""))
            assertThrows(Exception::class.java) { first.join() }
            assertTrue(account.error!!.contains("/login"))
            val next = account.playtest("CL" + "B".repeat(32))
            val a = JsonReader().parse(wire.bodies[0].second)
            val b = JsonReader().parse(wire.bodies[1].second)
            assertNotEquals(a.getString("attempt_secret"), b.getString("attempt_secret"))
            wire.replies[1].complete(PlatformResponse(200, tokens))
            assertEquals("tester", next.join().playerId)
        }
    }

    private fun awaitCalls(wire: Wire, count: Int) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        while (wire.replies.size < count && System.nanoTime() < deadline) Thread.yield()
        assertEquals(count, wire.replies.size)
    }
}
