package org.mobachess.screen

import com.badlogic.gdx.Gdx
import org.mobachess.session.account.AccountSession
import org.mobachess.transport.platform.PlatformAccountApi
import org.mobachess.transport.platform.PlatformFailure
import org.mobachess.transport.platform.SocialSnapshot
import java.util.concurrent.TimeUnit

/** Меню и список друзей используют один снимок. Методы вызываются в потоке отрисовки. */
class FriendsFeed(private val account: AccountSession) : AutoCloseable {
    var snapshot: SocialSnapshot? = null
        private set
    var error: String? = null
        private set
    var loading = false
        private set
    private var owner: String? = null
    private var revision = 0L
    private var nextRead = 0L
    private var closed = false

    fun refresh() {
        revision++
        nextRead = 0L
    }

    fun update() {
        if (closed) return
        val sessionId = account.identity?.sessionId
        if (sessionId != owner) {
            owner = sessionId
            snapshot = null
            error = null
            refresh()
        }
        if (sessionId == null || loading || (nextRead != 0L && System.nanoTime() - nextRead < 0)) return
        loading = true
        val requested = revision
        account.social().whenComplete { result, failure ->
            Gdx.app.postRunnable {
                if (closed) return@postRunnable
                loading = false
                if (sessionId != account.identity?.sessionId || requested != revision) return@postRunnable
                if (failure == null) {
                    snapshot = result
                    error = null
                } else {
                    error = (PlatformAccountApi.failure(failure) as? PlatformFailure)?.message ?: "Не удалось обновить список друзей."
                }
                nextRead = System.nanoTime() + TimeUnit.SECONDS.toNanos(if (failure == null) 5 else 10)
            }
        }
    }

    override fun close() {
        closed = true
        snapshot = null
    }
}
