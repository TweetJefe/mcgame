package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.session.account.AccountSession
import org.mobachess.session.account.PresenceActivity
import org.mobachess.transport.platform.PlatformAccountApi
import org.mobachess.transport.platform.PlatformFailure
import org.mobachess.transport.platform.PlatformHttpTransport
import org.mobachess.transport.platform.PlatformResponse
import org.mobachess.transport.platform.desktopDeviceName
import java.net.URI
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class PlatformAccountTest {
    private data class Call(val method: String, val uri: URI, val bearer: String?, val body: String?, val response: CompletableFuture<PlatformResponse>)
    private class Wire : PlatformHttpTransport {
        val calls = CopyOnWriteArrayList<Call>()
        override fun request(method: String, uri: URI, bearer: String?, body: String?): CompletableFuture<PlatformResponse> =
            CompletableFuture<PlatformResponse>().also { calls.add(Call(method, uri, bearer, body, it)) }
        fun reply(index: Int, status: Int = 200, body: String = "{}") { calls[index].response.complete(PlatformResponse(status, body)) }
    }
    private val now = Instant.parse("2026-12-02T12:00:00Z")
    private fun token(access: String = "access-one", refresh: String = "refresh-one", seconds: Int = 900) = """
        {"access_token":"$access","refresh_token":"$refresh","expires_in":$seconds,"refresh_expires_at":"2027-01-01T12:00:00Z",
         "session_id":"session","player_id":"player","username":"alice"}
    """
    private fun identity() = """{"player_id":"player","session_id":"session","username":"alice"}"""
    private fun account(wire: Wire, dispatch: (() -> Unit) -> Unit = { it() }) = AccountSession(
        PlatformAccountApi("http://127.0.0.1:8000", wire) { now }, dispatch) { now }
    private fun failed(future: CompletableFuture<*>): Throwable {
        try { future.get(1, TimeUnit.SECONDS); fail("Expected failure") } catch (error: Exception) {
            return error.cause ?: error
        }
        error("Unreachable")
    }

    @Test fun loginPreservesPasswordAndEscapesJsonWithoutLeakingSecretsInDtos() {
        val wire = Wire()
        account(wire).use { account ->
            val password = " \"Пароль\\with\nspaces "
            val login = account.login("ALICE", password)
            val request = JsonReader().parse(wire.calls.single().body)
            assertEquals(password, request.getString("password"))
            assertEquals(desktopDeviceName(), request.getString("device_name"))
            assertEquals("/v1/auth/login", wire.calls.single().uri.path)
            assertNull(wire.calls.single().bearer)
            wire.reply(0, body = token())
            assertEquals("alice", login.join().username)
            assertEquals("player", account.identity!!.playerId)
            assertFalse(account.state.toString().contains("access-one"))
        }
    }

    @Test fun concurrent401ResponsesRotateRefreshOnceAndRetryEachRequestOnlyOnce() {
        val wire = Wire()
        account(wire).use { account ->
            val login = account.login("alice", "password12345"); wire.reply(0, body = token()); login.join()
            val profile = account.profile(); val stats = account.loadStats()
            wire.reply(1, 401); wire.reply(2, 401)
            assertEquals(4, wire.calls.size)
            assertEquals("/v1/auth/refresh", wire.calls[3].uri.path)
            wire.reply(3, body = token("access-two", "refresh-two"))
            assertEquals(6, wire.calls.size)
            assertTrue(wire.calls.drop(4).all { it.bearer == "access-two" })
            wire.calls.indices.drop(4).forEach { index ->
                if (wire.calls[index].uri.path == "/v1/me") wire.reply(index, body = identity())
                else wire.reply(index, body = """{"player_id":"player","matches":0,"wins":0,"losses":0,"draws":0,"win_rate":0}""")
            }
            assertEquals("player", profile.join().playerId); assertEquals(0, stats.join().matches)
            val history = account.loadHistory(7, 14)
            assertEquals("limit=7&offset=14", wire.calls.last().uri.query)
            wire.reply(6, body = "[]"); assertTrue(history.join().isEmpty())
        }
    }

    @Test fun expiredAccessRefreshIsSingleFlightAndRotatedTokenIsUsedForLogout() {
        val wire = Wire()
        account(wire).use { account ->
            account.login("alice", "password12345"); wire.reply(0, body = token(seconds = 1))
            val first = account.profile(); val second = account.profile()
            assertEquals(2, wire.calls.size)
            wire.reply(1, body = token("new-access", "new-refresh"))
            assertEquals(4, wire.calls.size)
            wire.reply(2, body = identity()); wire.reply(3, body = identity()); first.join(); second.join()
            val logout = account.logout()
            assertNull(account.identity)
            assertEquals("new-refresh", JsonReader().parse(wire.calls[4].body).getString("refresh_token"))
            wire.reply(4, 204, ""); logout.join()
        }
    }

    @Test fun networkFailureKeepsIdentityAndDoesNotTriggerRefreshOrExposeResponseContent() {
        val wire = Wire()
        account(wire).use { account ->
            account.login("alice", "password12345"); wire.reply(0, body = token())
            val request = account.profile()
            wire.calls[1].response.completeExceptionally(IllegalStateException("raw access-one password12345"))
            assertTrue(failed(request) is PlatformFailure)
            assertEquals("alice", account.identity!!.username)
            assertEquals(2, wire.calls.size)
            assertFalse(account.error!!.contains("access-one")); assertFalse(account.error!!.contains("password12345"))
        }
    }

    @Test fun lostRefreshResponseIsNeverRetriedWithTheSameRotatingToken() {
        val wire = Wire()
        account(wire).use { account ->
            account.login("alice", "password12345"); wire.reply(0, body = token(seconds = 1))
            val first = account.profile()
            wire.calls[1].response.completeExceptionally(IllegalStateException("Connection lost"))
            failed(first); assertNotNull(account.identity)
            failed(account.profile()); assertEquals(2, wire.calls.size)
        }
    }

    @Test fun repeatedUnauthorizedAfterRefreshSignsOutWithoutAnInfiniteRetry() {
        val wire = Wire()
        account(wire).use { account ->
            account.login("alice", "password12345"); wire.reply(0, body = token())
            val profile = account.profile(); wire.reply(1, 401)
            wire.reply(2, body = token("new-access", "new-refresh")); wire.reply(3, 401)
            assertEquals(401, (failed(profile) as PlatformFailure).status)
            assertNull(account.identity); assertEquals(4, wire.calls.size)
        }
    }

    @Test fun logoutPreventsLateLoginAndQueuedUiCallbacksFromRestoringAnAccount() {
        val wire = Wire(); val ui = mutableListOf<() -> Unit>()
        account(wire) { ui.add(it) }.use { account ->
            val login = account.login("alice", "password12345")
            account.logout().join(); wire.reply(0, body = token())
            assertTrue(login.isCompletedExceptionally)
            ui.toList().forEach { it() }
            assertNull(account.identity); assertFalse(account.busy)
        }
    }

    @Test fun lateProfilePublicationCannotRestoreIdentityAfterConcurrentRefreshRejection() {
        val wire = Wire()
        val ui = ConcurrentLinkedQueue<() -> Unit>()
        val holdNext = AtomicBoolean(false)
        val profileAtDispatch = CountDownLatch(1)
        val releaseProfile = CountDownLatch(1)
        val dispatch: (() -> Unit) -> Unit = { action ->
            if (holdNext.compareAndSet(true, false)) {
                profileAtDispatch.countDown()
                check(releaseProfile.await(5, TimeUnit.SECONDS)) { "Profile dispatch was not released" }
            }
            ui.add(action)
        }
        fun drainUi() { while (true) (ui.poll() ?: break).invoke() }
        account(wire, dispatch).use { account ->
            account.login("alice", "password12345"); wire.reply(0, body = token()); drainUi()
            assertNotNull(account.identity)
            val profile = account.profile()
            val stats = account.loadStats()
            drainUi()
            holdNext.set(true)
            val response = Thread { wire.reply(1, body = identity()) }.apply { isDaemon = true; start() }
            try {
                assertTrue(profileAtDispatch.await(2, TimeUnit.SECONDS))
                wire.reply(2, 401)
                assertEquals("/v1/auth/refresh", wire.calls[3].uri.path)
                wire.reply(3, 401)
                failed(stats)
                drainUi()
                assertNull(account.identity)
            } finally { releaseProfile.countDown() }
            response.join(2000)
            assertFalse(response.isAlive)
            profile.get(1, TimeUnit.SECONDS)
            drainUi()
            assertNull("Late successful profile must not restore an expired account", account.identity)
            assertFalse(account.busy)
            assertEquals(401, (failed(account.profile()) as PlatformFailure).status)
            assertEquals(4, wire.calls.size)
        }
    }

    @Test fun sessionListReadsDeviceNamesAndDatesFromOlderAndNewerSessions() {
        val wire = Wire()
        val timestamp = "2026-12-02T13:00:00+01:00"
        fun row(id: String, current: Boolean, label: String) = """
            {"session_id":"$id","current":$current,"created_at":"$timestamp","last_used_at":"$timestamp",
             "expires_at":"2027-01-02T12:00:00Z"$label}
        """
        account(wire).use { account ->
            account.login("alice", "long password")
            wire.reply(0, body = token())
            val listing = account.listSessions()
            val call = wire.calls[1]
            assertEquals("GET", call.method)
            assertEquals("/v1/auth/sessions", call.uri.path)
            assertEquals("access-one", call.bearer)
            assertNull(call.body)
            val current = row("session", true, ""","device_name":"Windows (DESKTOP-A)"""")
            val legacy = row("second", false, "")
            val anonymous = row("third", false, ""","device_name":null""")
            wire.reply(1, body = "[$current,$legacy,$anonymous]")
            val rows = listing.join()
            assertEquals(listOf("Windows (DESKTOP-A)", null, null), rows.map { it.deviceName })
            assertEquals(listOf(true, false, false), rows.map { it.current })
            assertEquals(now, rows.first().createdAt)
            assertEquals(now, rows.first().lastUsedAt)
            assertEquals(Instant.parse("2027-01-02T12:00:00Z"), rows.first().expiresAt)
        }
    }

    @Test fun desktopLabelUsesOnlyAValidBoundedMachineName() {
        assertEquals("Windows (HOME-PC)", desktopDeviceName("Windows 11", "HOME-PC"))
        assertEquals("macOS", desktopDeviceName("Mac OS X", null))
        assertEquals("FreeBSD (work)", desktopDeviceName("FreeBSD", "work"))
        assertEquals("Linux", desktopDeviceName("Linux", "first\nsecond"))
        assertEquals("Windows", desktopDeviceName("Windows 10", "a".repeat(90)))
    }

    @Test fun presenceTracksIdlePauseAndResume() {
        val activity = PresenceActivity(0)
        val idle = TimeUnit.MINUTES.toNanos(5)
        assertEquals("online", activity.status(idle - 1))
        assertEquals("away", activity.status(idle))
        activity.interact(idle)
        assertEquals("online", activity.status(idle))
        activity.pause()
        activity.interact(idle + 1)
        assertEquals("away", activity.status(idle + 1))
        activity.resume(idle + 2)
        assertEquals("online", activity.status(idle + 2))
    }

    @Test fun friendsPollingDoesNotBlockAccountActionsAndDiscardsOldIdentity() {
        val wire = Wire()
        account(wire).use { account ->
            account.login("alice", "long password"); wire.reply(0, body = token())
            val heartbeat = account.presence("away")
            assertEquals("PUT", wire.calls[1].method)
            assertEquals("away", JsonReader().parse(wire.calls[1].body).getString("status"))
            assertEquals("access-one", wire.calls[1].bearer)
            assertFalse(account.busy)
            wire.reply(1, 204, ""); heartbeat.join()
            val snapshot = account.social()
            account.logout(); wire.reply(3, 204, "")
            wire.reply(2, body = """{"friends":[],"friend_requests":[],"match_invites":[]}""")
            assertTrue(snapshot.isCompletedExceptionally)
            assertNull(account.identity)
        }
    }

    @Test fun ticketUsesOnlyUserBearerAndRequiresSecureGameEndpoint() {
        val wire = Wire(); val api = PlatformAccountApi("https://example.test", wire) { now }
        api.use {
            val admission = api.ticket("user-access")
            val request = wire.calls.single()
            assertEquals("POST", request.method); assertEquals("/v1/game-access/ticket", request.uri.path)
            assertEquals("user-access", request.bearer); assertEquals("{}", request.body)
            wire.reply(0, body = """{"ticket":"opaque-secret","expires_at":"2026-12-02T12:00:45Z","server_url":"wss://game.test/ws","player_id":"player"}""")
            assertEquals("wss://game.test/ws", admission.join().serverUrl)
            assertFalse(admission.join().toString().contains("opaque-secret"))
        }
    }
    @Test fun sandboxTicketUsesSelectedPlatformUserBearerAndReturnedSecureEndpoint() {
        val wire = Wire()
        PlatformAccountApi("https://selected.example.test", wire) { now }.use { api ->
            val admission = api.sandboxTicket("user-access")
            val request = wire.calls.single()
            assertEquals("selected.example.test", request.uri.host)
            assertEquals("POST", request.method)
            assertEquals("/v1/game-access/sandbox/ticket", request.uri.path)
            assertEquals("user-access", request.bearer)
            assertEquals("{}", request.body)
            wire.reply(0, body="""{"ticket":"sandbox-opaque","expires_at":"2026-12-02T12:00:45Z","server_url":"wss://public-game.test/ws/sandbox","player_id":"player"}""")
            assertEquals("wss://public-game.test/ws/sandbox", admission.join().serverUrl)
            assertFalse(admission.join().toString().contains("sandbox-opaque"))
        }
        val unsafe = Wire()
        PlatformAccountApi("https://selected.example.test", unsafe) { now }.use { api ->
            val admission = api.sandboxTicket("user-access")
            unsafe.reply(0, body="""{"ticket":"sandbox-opaque","expires_at":"later","server_url":"ws://game.test/ws/sandbox","player_id":"player"}""")
            assertTrue(admission.isCompletedExceptionally)
        }
    }

    @Test fun sandboxTicketRefreshesExpiredAuthorizationAndNormalTicketRemainsMoba() {
        val wire = Wire()
        account(wire).use { account ->
            account.login("alice", "password12345"); wire.reply(0, body=token())
            val sandbox = account.sandboxTicket()
            assertEquals("access-one", wire.calls[1].bearer)
            assertEquals("/v1/game-access/sandbox/ticket", wire.calls[1].uri.path)
            wire.reply(1, 401)
            assertEquals("/v1/auth/refresh", wire.calls[2].uri.path)
            wire.reply(2, body=token("access-two", "refresh-two"))
            assertEquals("access-two", wire.calls[3].bearer)
            assertEquals("/v1/game-access/sandbox/ticket", wire.calls[3].uri.path)
            wire.reply(3, body="""{"ticket":"sandbox-new","expires_at":"later","server_url":"wss://chosen.test/ws/sandbox","player_id":"player"}""")
            assertEquals("wss://chosen.test/ws/sandbox", sandbox.join().serverUrl)
            assertNotNull(account.identity)
            val normal = account.ticket()
            assertEquals("/v1/game-access/ticket", wire.calls[4].uri.path)
            assertEquals("access-two", wire.calls[4].bearer)
            wire.reply(4, body="""{"ticket":"moba-new","expires_at":"later","server_url":"wss://chosen.test/ws","player_id":"player"}""")
            assertEquals("wss://chosen.test/ws", normal.join().serverUrl)
        }
    }

    @Test fun sandboxTicketRequiresAccountAndDoesNotInventLocalCredentials() {
        val wire = Wire()
        account(wire).use { account ->
            assertEquals(401, (failed(account.sandboxTicket()) as PlatformFailure).status)
            assertTrue(wire.calls.isEmpty())
        }
    }

}
