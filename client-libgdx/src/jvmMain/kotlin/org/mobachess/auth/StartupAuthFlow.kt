package org.mobachess.auth

import org.mobachess.transport.platform.PlatformAccountApi
import org.mobachess.transport.platform.PlatformFailure
import java.util.concurrent.CompletableFuture

internal enum class AuthEntry { REGISTER, LOGIN }
internal enum class StartupAuthState { CHECKING, REGISTER, LOGIN, READY, ERROR }

/** Решает, куда перейти после восстановления, и игнорирует ответы закрытого экрана. */
internal class StartupAuthFlow(
    private val restore: () -> CompletableFuture<Boolean>,
    private val dispatch: (() -> Unit) -> Unit,
) : AutoCloseable {
    var state = StartupAuthState.CHECKING
        private set
    private var closed = false
    private var attempt = 0
    private var failedBefore = false

    fun start() {
        if (closed) return
        val current = ++attempt
        state = StartupAuthState.CHECKING
        val request = try { restore() } catch (failure: Exception) {
            CompletableFuture.failedFuture(failure)
        }
        request.whenComplete { restored, failure ->
            dispatch {
                if (!closed && attempt == current) {
                    state = when {
                        failure == null && restored == true -> StartupAuthState.READY
                        failure == null -> if (failedBefore) StartupAuthState.LOGIN else StartupAuthState.REGISTER
                        (PlatformAccountApi.failure(failure) as? PlatformFailure)?.status in listOf(401, 403) -> StartupAuthState.LOGIN
                        else -> StartupAuthState.ERROR
                    }
                    if (failure != null) failedBefore = true
                }
            }
        }
    }

    override fun close() { closed = true }
}
