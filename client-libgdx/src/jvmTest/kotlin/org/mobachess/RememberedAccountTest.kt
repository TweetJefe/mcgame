package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

class RememberedAccountTest {
    private val now = Instant.parse("2026-12-02T12:00:00Z")
    private val key = "k".repeat(43)
    private val nextKey = "N".repeat(43)

    private class Store : SecureSessionStore {
        @Volatile var value: String? = null
        @Volatile var failClear = false
        @Volatile var failWrite = false
        val written = CopyOnWriteArrayList<String>()
        override fun read(): String? = value
        override fun clear() { check(!failClear); value = null }
        override fun write(refreshToken: String) {
            check(!failWrite)
            value = refreshToken
            written.add(refreshToken)
        }
    }

    private fun session(
        store: SecureSessionStore?,
        wire: (String, String?, JsonValue?) -> CompletableFuture<PlatformResponse>
    ): AccountSession {
        val transport = object : PlatformHttpTransport {
            override fun request(method: String, uri: URI, bearer: String?, body: String?): CompletableFuture<PlatformResponse> {
                return wire(uri.path, bearer, body?.let { JsonReader().parse(it) })
            }
        }
        val api = PlatformAccountApi("https://platform.example", transport) { now }
        return AccountSession(api, { it() }, { now }) { store }
    }

    private fun response(body: String = "{}", status: Int = 200) = CompletableFuture.completedFuture(PlatformResponse(status, body))

    private fun tokens(refresh: String, registration: Boolean = false, ttl: Int = 900, sessionId: String = "session"): String {
        val registrationField = if (registration) ""","recovery_key":"$key"""" else ""
        return """{"access_token":"access","refresh_token":"$refresh","expires_in":$ttl,
            "refresh_expires_at":"2027-01-01T12:00:00Z","session_id":"$sessionId","player_id":"player",
            "username":"alice"$registrationField}"""
    }

    private fun <T> CompletableFuture<T>.waitFor(): T = get(4, TimeUnit.SECONDS)

    @Test fun onlyRefreshSurvivesCloseAndRestoringConsumesAndReplacesItBeforeLogout() {
        val store = Store()
        session(store) { path, _, _ ->
            assertEquals("/v1/auth/register", path)
            response(tokens("first-refresh", registration = true))
        }.use { account ->
            account.register("alice", "long-password").waitFor()
            assertEquals(key, account.pendingRecoveryKey)
            assertFalse(account.state.toString().contains(key))
            account.acknowledgeRecoveryKey()
            assertNull(account.pendingRecoveryKey)
        }
        assertEquals(listOf("first-refresh"), store.written)
        assertEquals("first-refresh", store.value)
        session(store) { path, _, fields ->
            when (path) {
                "/v1/auth/refresh" -> {
                    assertNull(store.value)
                    assertEquals("first-refresh", fields!!.getString("refresh_token"))
                    response(tokens("second-refresh"))
                }
                "/v1/auth/logout" -> {
                    assertEquals("second-refresh", fields!!.getString("refresh_token"))
                    response(status = 204)
                }
                else -> error("Unexpected path")
            }
        }.use { account ->
            assertEquals("alice", account.restore().waitFor()!!.username)
            assertEquals("second-refresh", store.value)
            assertNull(account.pendingRecoveryKey)
            account.logout().waitFor()
            assertNull(store.value)
        }
        session(store) { _, _, _ -> error("Unexpected request") }.use { account ->
            assertNull(account.restore().waitFor())
        }
    }

    @Test fun recoveryAndRotationDisplaySuccessorOnceAndWrongPasswordKeepsSession() {
        val store = Store()
        var rotations = 0
        session(store) { path, bearer, fields ->
            when (path) {
                "/v1/auth/recover" -> {
                    assertNull(bearer)
                    assertEquals(key, fields!!.getString("recovery_key"))
                    assertEquals("New password 123", fields.getString("new_password"))
                    assertEquals("alice", fields.getString("username"))
                    response("""{"recovery_key":"$nextKey"}""")
                }
                "/v1/auth/login" -> response(tokens("refresh"))
                "/v1/auth/recovery-key" -> {
                    assertEquals("access", bearer)
                    rotations++
                    if (fields!!.getString("current_password") == "New password 123") response("""{"recovery_key":"$key"}""")
                    else response(status = 403)
                }
                else -> error("Unexpected request")
            }
        }.use { account ->
            account.recover("alice", key, "New password 123").waitFor()
            assertNull(account.identity)
            assertEquals(nextKey, account.pendingRecoveryKey)
            account.acknowledgeRecoveryKey()
            assertNull(account.pendingRecoveryKey)
            account.login("alice", "New password 123", remember = false).waitFor()
            val error = assertThrows(ExecutionException::class.java) { account.rotateRecoveryKey("wrong password").waitFor() }
            assertEquals("Проверьте текущий пароль", error.cause?.message)
            assertNotNull(account.identity)
            assertNull(account.pendingRecoveryKey)
            account.rotateRecoveryKey("New password 123").waitFor()
            assertEquals(key, account.pendingRecoveryKey)
            assertEquals(2, rotations)
            assertTrue(store.written.isEmpty())
        }
    }

    @Test fun lostRefreshResponseLeavesNoStoredCredentialForNextLaunch() {
        val store = Store()
        session(store) { path, _, _ ->
            when (path) {
                "/v1/auth/login" -> response(tokens("one-use", ttl = 1))
                "/v1/auth/refresh" -> {
                    assertNull(store.value)
                    CompletableFuture.failedFuture(IllegalStateException("wire"))
                }
                else -> error("Unexpected request")
            }
        }.use { account ->
            account.login("alice", "password 123").waitFor()
            assertThrows(ExecutionException::class.java) { account.profile().waitFor() }
            assertNull(store.value)
        }
        session(store) { _, _, _ -> error("Used token was retried") }.use { assertNull(it.restore().waitFor()) }
    }

    @Test fun lateRefreshAfterLogoutCannotWriteRotatedToken() {
        val store = Store()
        store.value = "old-refresh"
        val invoked = CountDownLatch(1)
        val delayed = CompletableFuture<PlatformResponse>()
        val revoked = CopyOnWriteArrayList<String>()
        session(store) { path, _, fields ->
            when (path) {
                "/v1/auth/refresh" -> { invoked.countDown(); delayed }
                "/v1/auth/logout" -> { revoked.add(fields!!.getString("refresh_token")); response(status = 204) }
                else -> error("Unexpected request")
            }
        }.use { account ->
            val restoring = account.restore()
            assertTrue(invoked.await(4, TimeUnit.SECONDS))
            account.logout().waitFor()
            delayed.complete(PlatformResponse(200, tokens("too-late")))
            assertTrue(restoring.isCompletedExceptionally)
            assertNull(account.identity)
            assertNull(store.value)
            assertTrue(store.written.isEmpty())
            assertEquals(listOf("old-refresh"), revoked)
        }
    }

    @Test fun unavailableVaultAllowsOnlineSignInWithExplicitStorageWarning() {
        session(null) { _, _, _ -> response(tokens("refresh")) }.use { account ->
            account.login("alice", "password 123").waitFor()
            assertNotNull(account.identity)
            assertNotNull(account.state.storageWarning)
        }
    }

    @Test fun throttledStartupKeepsTokenForRetryAndLocalClearFailureSendsNoRequest() {
        val store = Store()
        store.value = "original-refresh"
        var refreshCount = 0
        session(store) { path, _, fields ->
            when (path) {
                "/v1/auth/refresh" -> {
                    refreshCount++
                    assertNull(store.value)
                    if (refreshCount == 1) response(status = 429) else {
                        assertEquals(if (refreshCount == 2) "original-refresh" else "new-refresh",
                            fields!!.getString("refresh_token"))
                        response(tokens("new-refresh", ttl = if (refreshCount == 2) 1 else 900))
                    }
                }
                "/v1/me" -> response("""{"player_id":"player","username":"alice","session_id":"session"}""")
                else -> error("Unexpected request")
            }
        }.use { account ->
            assertThrows(ExecutionException::class.java) { account.restore().waitFor() }
            assertEquals("original-refresh", store.value)
            assertEquals("alice", account.restore().waitFor()?.username)
            store.failClear = true
            assertThrows(ExecutionException::class.java) { account.profile().waitFor() }
            assertEquals(2, refreshCount)
            store.failClear = false
            assertEquals("alice", account.profile().waitFor().username)
            assertEquals(3, refreshCount)
        }
    }

    @Test fun retainedOldCredentialIsReportedWhenReplacementFails() {
        val store = Store().apply { value = "old-account"; failClear = true; failWrite = true }
        session(store) { _, _, _ -> response(tokens("new-account")) }.use { account ->
            account.login("alice", "long password").waitFor()
            assertEquals("old-account", store.value)
            assertTrue(account.state.storageWarning.orEmpty().contains("прежний аккаунт"))
        }
    }

    @Test fun revokingAnotherSessionKeepsTheSavedLoginAndSelfRevocationRemovesIt() {
        val ownId = "9caf0422-1c2a-41d4-8b2f-7917b1ea6929"
        val otherId = "917953f5-610e-4e16-bc0c-6ae199700d12"
        val store = Store()
        val revoked = mutableListOf<String>()
        var reject = true
        session(store) { path, bearer, fields ->
            when (path) {
                "/v1/auth/login" -> response(tokens("saved", sessionId = ownId))
                "/v1/auth/sessions/$ownId", "/v1/auth/sessions/$otherId" -> {
                    assertEquals("access", bearer)
                    assertNull(fields)
                    if (reject) response(status = 503) else {
                        revoked.add(path.substringAfterLast('/'))
                        response(status = 204)
                    }
                }
                else -> error("Unexpected path")
            }
        }.use { account ->
            account.login("alice", "long password").waitFor()
            assertThrows(ExecutionException::class.java) { account.revokeSession(ownId).waitFor() }
            assertEquals("saved", store.value)
            assertEquals(ownId, account.identity?.sessionId)
            reject = false
            account.revokeSession(otherId).waitFor()
            assertEquals("saved", store.value)
            assertEquals(ownId, account.identity?.sessionId)
            account.revokeSession(ownId).waitFor()
            assertNull(store.value)
            assertNull(account.identity)
            assertEquals(listOf(otherId, ownId), revoked)
        }
    }

    @Test fun globalRevocationStaysSuccessfulWhenAnotherRequestSeesRevocationFirst() {
        val store = Store()
        val confirmed = CompletableFuture<PlatformResponse>()
        session(store) { path, bearer, fields ->
            when (path) {
                "/v1/auth/login" -> response(tokens("saved"))
                "/v1/auth/logout-all" -> {
                    assertEquals("access", bearer)
                    assertNull(fields)
                    confirmed
                }
                "/v1/me", "/v1/auth/refresh" -> response(status = 401)
                else -> error("Unexpected path")
            }
        }.use { account ->
            account.login("alice", "long password").waitFor()
            val revocation = account.logoutAll()
            assertThrows(ExecutionException::class.java) { account.profile().waitFor() }
            assertNull(account.identity)
            confirmed.complete(PlatformResponse(204, ""))
            revocation.waitFor()
            assertNull(store.value)
            assertFalse(account.busy)
            assertNull(account.error)
        }
    }

    @Test fun oldRevocationResponseCannotClearANewerLogin() {
        val store = Store()
        val confirmed = CompletableFuture<PlatformResponse>()
        session(store) { path, _, fields ->
            when (path) {
                "/v1/auth/login" -> response(tokens(fields!!.getString("username"), sessionId = fields.getString("username")))
                "/v1/auth/logout-all" -> confirmed
                else -> error("Unexpected path")
            }
        }.use { account ->
            account.login("first", "long password").waitFor()
            val revocation = account.logoutAll()
            account.login("second", "long password").waitFor()
            confirmed.complete(PlatformResponse(204, ""))
            assertTrue(revocation.isCompletedExceptionally)
            assertEquals("second", account.identity?.sessionId)
            assertEquals("second", store.value)
        }
    }
}

