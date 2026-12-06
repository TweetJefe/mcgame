package org.mobachess.auth

import org.junit.Assert.*
import org.junit.Test
import org.mobachess.transport.platform.PlatformFailure
import java.util.concurrent.CompletableFuture

class StartupAuthFlowTest {
    @Test fun missingSessionOpensRegistrationAndRestoredSessionOpensMenu() {
        for ((restored, expected) in listOf(false to StartupAuthState.REGISTER, true to StartupAuthState.READY)) {
            val result = CompletableFuture<Boolean>()
            val flow = StartupAuthFlow({ result }, { it() })
            flow.start()
            assertEquals(StartupAuthState.CHECKING, flow.state)
            result.complete(restored)
            assertEquals(expected, flow.state)
        }
    }

    @Test fun rejectedSessionRequestsLoginInsteadOfRegistration() {
        for (status in listOf(401, 403)) {
            val flow = StartupAuthFlow(
                { CompletableFuture.failedFuture(PlatformFailure(status, "Rejected")) }, { it() })
            flow.start()
            assertEquals(StartupAuthState.LOGIN, flow.state)
        }
    }

    @Test fun connectionFailureStaysOnErrorAndCanRetry() {
        var requests = 0
        val flow = StartupAuthFlow({
            requests++
            if (requests == 1) CompletableFuture.failedFuture(PlatformFailure(null, "Offline"))
            else CompletableFuture.completedFuture(true)
        }, { it() })
        flow.start()
        assertEquals(StartupAuthState.ERROR, flow.state)
        flow.start()
        assertEquals(StartupAuthState.READY, flow.state)
        assertEquals(2, requests)
    }

    @Test fun consumedRefreshAfterFailureRequestsLogin() {
        var requests = 0
        val flow = StartupAuthFlow({
            requests++
            if (requests == 1) CompletableFuture.failedFuture(PlatformFailure(503, "Offline"))
            else CompletableFuture.completedFuture(false)
        }, { it() })
        flow.start()
        flow.start()
        assertEquals(StartupAuthState.LOGIN, flow.state)
    }

    @Test fun closedScreenIgnoresPendingResponse() {
        val response = CompletableFuture<Boolean>()
        val queued = mutableListOf<() -> Unit>()
        val flow = StartupAuthFlow({ response }, { queued.add(it) })
        flow.start()
        response.complete(true)
        flow.close()
        queued.forEach { it() }
        assertEquals(StartupAuthState.CHECKING, flow.state)
    }

    @Test fun oldAttemptCannotOverrideNewAttempt() {
        val first = CompletableFuture<Boolean>()
        val second = CompletableFuture<Boolean>()
        var requests = 0
        val flow = StartupAuthFlow({ if (requests++ == 0) first else second }, { it() })
        flow.start()
        flow.start()
        second.complete(true)
        first.complete(false)
        assertEquals(StartupAuthState.READY, flow.state)
    }
}
