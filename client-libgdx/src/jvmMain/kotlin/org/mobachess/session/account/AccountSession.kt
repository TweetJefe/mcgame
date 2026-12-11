package org.mobachess.session.account

import com.badlogic.gdx.Gdx
import org.mobachess.transport.platform.AccountDeviceSession
import org.mobachess.transport.platform.AccountIdentity
import org.mobachess.transport.platform.AccountMatch
import org.mobachess.transport.platform.AccountStats
import org.mobachess.transport.platform.AccountTokens
import org.mobachess.transport.platform.GameAdmission
import org.mobachess.transport.platform.PlatformAccountApi
import org.mobachess.transport.platform.PlatformFailure
import org.mobachess.transport.platform.SocialSnapshot
import java.time.Instant
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class AccountState(
    val identity: AccountIdentity? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val stats: AccountStats? = null,
    val matches: List<AccountMatch> = emptyList(),
    val storageWarning: String? = null
)

/** Поколение защищает от поздних сетевых ответов, очередь хранилища сохраняет порядок смены токенов. */
class AccountSession(
    private val api: PlatformAccountApi,
    private val dispatch: (() -> Unit) -> Unit,
    private val now: () -> Instant,
    storeFactory: (() -> SecureSessionStore?)?
) : AutoCloseable {
    constructor(api: PlatformAccountApi, dispatch: (() -> Unit) -> Unit = ::onUi, now: () -> Instant = Instant::now) :
        this(api, dispatch, now, null)

    constructor(backendUrl: String, dispatch: (() -> Unit) -> Unit = ::onUi) :
        this(PlatformAccountApi(backendUrl), dispatch, Instant::now, { openSecureSessionStore(backendUrl) })

    val backendUrl: String get() = api.backendUrl
    @Volatile var state = AccountState(); private set
    val identity: AccountIdentity? get() = state.identity
    val busy: Boolean get() = state.busy
    val error: String? get() = state.error
    val stats: AccountStats? get() = state.stats
    val matches: List<AccountMatch> get() = state.matches
    @Volatile var pendingRecoveryKey: String? = null; private set
    fun acknowledgeRecoveryKey() = synchronized(lock) { pendingRecoveryKey = null }

    private val lock = Any()
    private val vault = storeFactory?.let(::SessionVault)
    private var generation = 0L
    private var credentials: AccountTokens? = null
    private var refreshFlight: CompletableFuture<AccountTokens>? = null
    private var refreshUncertain = false
    private var remember = false
    private var storageWarning: String? = null
    private var restoreFlight: CompletableFuture<AccountIdentity?>? = null
    private var restoreClaim: CompletableFuture<String?>? = null
    private var rotatingKey = false
    private var operations = 0
    private var closed = false
    private var playtestAttempt: Pair<String, String>? = null

    private class Grant(val tokens: AccountTokens, val key: String? = null)

    fun login(username: String, password: String, remember: Boolean = true): CompletableFuture<AccountIdentity> =
        authenticate(remember) { api.login(username, password).thenApply { Grant(it) } }

    fun register(username: String, password: String, remember: Boolean = true): CompletableFuture<AccountIdentity> =
        authenticate(remember) {
            api.register(username, password).thenApply { Grant(it.tokens, it.recoveryKey) }
        }

    fun playtest(code: String, remember: Boolean = true): CompletableFuture<AccountIdentity> {
        val normalized = code.trim().uppercase(Locale.ROOT).replace("-", "").replace(" ", "")
        val fingerprint = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8)))
        val attempt = synchronized(lock) {
            playtestAttempt?.takeIf { it.first == fingerprint }?.second ?: run {
                val random = ByteArray(32).also { SecureRandom().nextBytes(it) }
                Base64.getUrlEncoder().withoutPadding().encodeToString(random).also {
                    playtestAttempt = fingerprint to it
                }
            }
        }
        return authenticate(remember) { api.playtest(normalized, attempt).thenApply { Grant(it) } }
            .thenApply { identity ->
                synchronized(lock) { if (playtestAttempt?.second == attempt) playtestAttempt = null }
                identity
            }
    }

    private fun authenticate(remember: Boolean, request: () -> CompletableFuture<Grant>): CompletableFuture<AccountIdentity> {
        val epoch = synchronized(lock) { begin(remember) }
        publish(epoch) { AccountState(busy = true) }
        return observeSignIn(epoch, forgetForNewAccount(epoch).thenCompose {
            synchronized(lock) { requireCurrent(epoch) }
            request()
        }
            .thenCompose { accept(epoch, it) })
    }

    /** Сохранённый refresh одноразовый. Сначала удаляем его из хранилища, затем отправляем запрос. */
    fun restore(): CompletableFuture<AccountIdentity?> = synchronized(lock) {
        if (closed) return@synchronized cancelled()
        credentials?.let { return@synchronized CompletableFuture.completedFuture(it.identity) }
        restoreFlight?.let { return@synchronized it }
        val epoch = begin(true)
        publish(epoch) { AccountState(busy = true) }
        val claim = withStore(epoch) { store ->
            store?.read()?.also { store.clear() }
        }
        restoreClaim = claim
        val future = claim.thenCompose { saved ->
            synchronized(lock) { requireCurrent(epoch) }
            if (saved == null) CompletableFuture.completedFuture(null)
            else exchange(epoch, saved).thenCompose { accept(epoch, Grant(it)) }.thenApply<AccountIdentity?> { it }
        }
        val result = CompletableFuture<AccountIdentity?>()
        restoreFlight = result
        observeSignIn(epoch, future).whenComplete { identity, failure ->
            synchronized(lock) {
                if (generation == epoch) {
                    restoreClaim = null
                    restoreFlight = null
                }
            }
            if (failure == null) result.complete(identity) else result.completeExceptionally(failure)
        }
        result
    }

    private fun accept(epoch: Long, grant: Grant): CompletableFuture<AccountIdentity> = synchronized(lock) {
        if (closed || generation != epoch) return@synchronized cancelled()
        credentials = grant.tokens
        pendingRecoveryKey = grant.key
        save(epoch, grant.tokens.refreshToken).thenApply { grant.tokens.identity }
    }

    private fun <T> observeSignIn(epoch: Long, future: CompletableFuture<T>): CompletableFuture<T> {
        return future.handle { value, failure ->
            synchronized(lock) { requireCurrent(epoch) }
            if (failure != null) {
                val error = safeFailure(failure)
                publish(epoch) { AccountState(error = error.message) }
                throw error
            }
            publish(epoch) { AccountState(identity = credentials?.identity, busy = operations > 0) }
            value
        }
    }

    private fun begin(rememberSession: Boolean): Long {
        check(!closed) { "Account session is closed" }
        generation++
        credentials = null
        pendingRecoveryKey = null
        refreshFlight = null
        restoreFlight = null
        restoreClaim = null
        rotatingKey = false
        refreshUncertain = false
        operations = 0
        storageWarning = null
        remember = rememberSession
        return generation
    }

    fun logout(): CompletableFuture<Unit> {
        val known: CompletableFuture<String?>?
        val epoch: Long
        val forgotten: CompletableFuture<String?>
        synchronized(lock) {
            if (closed) return cancelled()
            // Logout принимает и уже использованный refresh той же серверной сессии.
            known = credentials?.let { CompletableFuture.completedFuture(it.refreshToken) } ?: restoreClaim
            epoch = begin(false)
            forgotten = withStore(epoch) { store ->
                val saved = if (known == null) store?.read() else null
                store?.clear()
                saved
            }
        }
        publish(epoch) { AccountState() }
        val revoked = (known ?: forgotten).thenCompose { raw ->
            raw?.let { api.logout(it) } ?: CompletableFuture.completedFuture(Unit)
        }
        return CompletableFuture.allOf(forgotten, revoked).handle { _, failure ->
            if (failure != null) {
                val error = safeFailure(failure)
                publish(epoch) { it.copy(error = error.message) }
                throw error
            }
            Unit
        }
    }

    fun recover(username: String, recoveryKey: String, newPassword: String): CompletableFuture<Unit> {
        val epoch = synchronized(lock) {
            if (credentials != null) return CompletableFuture.failedFuture(PlatformFailure(null, "Сначала выйдите из аккаунта"))
            begin(false)
        }
        publish(epoch) { AccountState(busy = true) }
        val future = api.recover(username, recoveryKey, newPassword).thenCompose { key ->
            synchronized(lock) {
                requireCurrent(epoch)
                pendingRecoveryKey = key
                forgetForNewAccount(epoch)
            }
        }
        return observeSignIn(epoch, future)
    }

    fun rotateRecoveryKey(currentPassword: String): CompletableFuture<Unit> {
        val epoch = synchronized(lock) {
            if (rotatingKey) return CompletableFuture.failedFuture(PlatformFailure(null, "Ключ уже обновляется"))
            rotatingKey = true
            generation
        }
        return protected({ api.rotateRecoveryKey(it, currentPassword) }) { old, _ -> old }
            .thenApply { key ->
                synchronized(lock) {
                    requireCurrent(epoch)
                    if (credentials == null) throw CancellationException("Account changed")
                    pendingRecoveryKey = key
                }
            }.whenComplete { _, _ ->
                synchronized(lock) { if (generation == epoch) rotatingKey = false }
            }
    }

    fun profile(): CompletableFuture<AccountIdentity> = protected(api::profile) { old, value -> old.copy(identity = value) }
    fun listSessions(): CompletableFuture<List<AccountDeviceSession>> =
        protected(api::listSessions) { old, _ -> old }

    fun revokeSession(sessionId: String): CompletableFuture<Unit> = revoke(sessionId)

    fun logoutAll(): CompletableFuture<Unit> = revoke(null)

    private fun revoke(sessionId: String?): CompletableFuture<Unit> = synchronized(lock) {
        val epoch = generation
        val endsCurrent = sessionId == null || sessionId.equals(credentials?.identity?.sessionId, ignoreCase = true)
        val confirmed = protected({ access ->
            if (sessionId == null) api.logoutAll(access) else api.revokeSession(access, sessionId)
        }, confirmedMutation = true) { old, _ -> old }
        if (endsCurrent) confirmed.thenCompose { forgetRevokedSession(epoch) } else confirmed
    }

    private fun forgetRevokedSession(epoch: Long): CompletableFuture<Unit> = synchronized(lock) {
        if (closed || generation != epoch) return@synchronized cancelled()
        val next = begin(false)
        publish(next) { AccountState() }
        withStore(next) { it?.clear() }.handle { _, failure ->
            if (failure != null) {
                synchronized(lock) {
                    if (generation == next) storageWarning = "Сессия завершена. Не удалось удалить локальную запись входа."
                }
                publish(next) { it }
            }
            Unit
        }
    }

    fun loadStats(): CompletableFuture<AccountStats> = protected(api::stats) { old, value -> old.copy(stats = value) }
    fun loadHistory(limit: Int = 20, offset: Int = 0): CompletableFuture<List<AccountMatch>> =
        protected({ api.history(it, limit, offset) }) { old, value -> old.copy(matches = value) }
    fun sandboxTicket(): CompletableFuture<GameAdmission> = protected(api::sandboxTicket) { old, _ -> old }
    fun ticket(): CompletableFuture<GameAdmission> = protected(api::ticket) { old, _ -> old }

    fun social(): CompletableFuture<SocialSnapshot> = socialRequest(api::social)
    fun presence(status: String) = socialRequest { api.presence(it, status) }
    fun addFriend(username: String) = socialRequest { api.addFriend(it, username) }
    fun acceptFriend(id: String) = socialRequest { api.acceptFriend(it, id) }
    fun cancelFriendRequest(id: String) = socialRequest { api.cancelFriendRequest(it, id) }
    fun removeFriend(playerId: String) = socialRequest { api.removeFriend(it, playerId) }
    fun inviteFriend(playerId: String) = socialRequest { api.inviteFriend(it, playerId) }
    fun acceptInvite(id: String) = socialRequest { api.acceptInvite(it, id) }
    fun cancelInvite(id: String) = socialRequest { api.cancelInvite(it, id) }
    fun inviteTicket(id: String) = socialRequest { api.inviteTicket(it, id) }

    // Фоновый опрос и статусы друзей не должны блокировать форму аккаунта.
    private fun <T> socialRequest(request: (String) -> CompletableFuture<T>): CompletableFuture<T> {
        val epoch = synchronized(lock) {
            if (closed || credentials == null) return CompletableFuture.failedFuture(PlatformFailure(401, "Выполните вход в аккаунт"))
            generation
        }
        return withAccess(epoch, request).handle { value, failure ->
            synchronized(lock) { requireCurrent(epoch) }
            if (failure != null) throw safeFailure(failure)
            value
        }
    }

    private fun <T> withAccess(epoch: Long, request: (String) -> CompletableFuture<T>) =
        access(epoch).thenCompose { tokens -> authorized(epoch, tokens, request, true) }

    private fun <T> protected(
        request: (String) -> CompletableFuture<T>,
        confirmedMutation: Boolean = false,
        update: (AccountState, T) -> AccountState
    ): CompletableFuture<T> {
        val epoch = synchronized(lock) {
            if (closed || credentials == null) return CompletableFuture.failedFuture(PlatformFailure(401, "Выполните вход в аккаунт"))
            operations++; generation
        }
        publish(epoch) { if (credentials == null) it else it.copy(busy = true, error = null) }
        val result = CompletableFuture<T>()
        withAccess(epoch, request).whenComplete { value, failure ->
            val current = synchronized(lock) {
                if (closed || generation != epoch) false else {
                    operations--
                    // При отзыве параллельный запрос может получить 401 раньше, чем придёт подтверждение 204.
                    failure != null || credentials != null || confirmedMutation
                }
            }
            if (!current) result.completeExceptionally(CancellationException("Account changed"))
            else if (failure != null) {
                val error = safeFailure(failure)
                publish(epoch) { it.copy(busy = credentials != null && operations > 0, error = error.message) }
                result.completeExceptionally(error)
            } else {
                publish(epoch) {
                    if (credentials == null) it else update(it, value).copy(busy = operations > 0, error = null)
                }
                result.complete(value)
            }
        }
        return result
    }

    private fun access(epoch: Long): CompletableFuture<AccountTokens> = synchronized(lock) {
        val tokens = credentials
        if (closed || generation != epoch || tokens == null) return@synchronized cancelled()
        if (tokens.expiresAt.isAfter(now().plusSeconds(10))) CompletableFuture.completedFuture(tokens)
        else refresh(epoch, tokens)
    }

    private fun <T> authorized(epoch: Long, tokens: AccountTokens, request: (String) -> CompletableFuture<T>, retry: Boolean): CompletableFuture<T> {
        val result = CompletableFuture<T>()
        val future = try { request(tokens.accessToken) } catch (error: Exception) { CompletableFuture.failedFuture(error) }
        future.whenComplete { value, failure ->
            if (failure == null) { result.complete(value); return@whenComplete }
            val error = PlatformAccountApi.failure(failure)
            if (error is PlatformFailure && error.status == 401) {
                if (retry) refresh(epoch, tokens).thenCompose { authorized(epoch, it, request, false) }
                    .whenComplete { retried, failed -> if (failed == null) result.complete(retried) else result.completeExceptionally(failed) }
                else {
                    expire(epoch, tokens)
                    result.completeExceptionally(error)
                }
            } else result.completeExceptionally(error)
        }
        return result
    }

    private fun refresh(epoch: Long, observed: AccountTokens): CompletableFuture<AccountTokens> = synchronized(lock) {
        val current = credentials
        if (closed || generation != epoch || current == null) return@synchronized cancelled()
        if (current !== observed) return@synchronized CompletableFuture.completedFuture(current)
        refreshFlight?.let { return@synchronized it }
        if (refreshUncertain) return@synchronized CompletableFuture.failedFuture(PlatformFailure(null,
            "Ответ обновления сессии потерян. Выполните вход снова"))
        val result = CompletableFuture<AccountTokens>()
        refreshFlight = result
        val remove = if (remember) withStore(epoch) { it?.clear() } else CompletableFuture.completedFuture(null)
        var sent = false
        remove.thenCompose {
            synchronized(lock) {
                requireCurrent(epoch)
                sent = true
                exchange(epoch, current.refreshToken)
            }
        }.whenComplete { rotated, failure ->
            synchronized(lock) {
                if (closed || generation != epoch || credentials !== current) {
                    result.completeExceptionally(CancellationException("Account changed"))
                } else if (failure == null) {
                    credentials = rotated
                    save(epoch, rotated.refreshToken).whenComplete { _, _ ->
                        synchronized(lock) {
                            if (generation == epoch && credentials === rotated) {
                                refreshFlight = null
                                result.complete(rotated)
                            } else result.completeExceptionally(CancellationException("Account changed"))
                        }
                    }
                } else {
                    refreshFlight = null
                    val error = safeFailure(failure)
                    if (error.status == 401) expire(epoch, current)
                    else refreshUncertain = sent && error.status != 429
                    result.completeExceptionally(error)
                }
            }
        }
        result
    }

    private fun exchange(epoch: Long, raw: String): CompletableFuture<AccountTokens> =
        api.refresh(raw).exceptionallyCompose { failure ->
            // Лимит запросов проверяется до ротации. Только в этом случае старый токен заведомо пригоден.
            if (safeFailure(failure).status == 429) save(epoch, raw).thenCompose { CompletableFuture.failedFuture(failure) }
            else CompletableFuture.failedFuture(failure)
        }

    private fun save(epoch: Long, raw: String): CompletableFuture<Unit> = synchronized(lock) {
        if (closed || generation != epoch) return@synchronized cancelled()
        if (!remember || vault == null) return@synchronized CompletableFuture.completedFuture(Unit)
        withStore(epoch) { store ->
            store?.write(raw)
            store != null
        }.handle { written, failure ->
            synchronized(lock) {
                if (generation == epoch) {
                    if (written == true && failure == null) storageWarning = null
                    else if (storageWarning == null) storageWarning = STORAGE_WARNING
                }
            }
        }
    }

    private fun forgetForNewAccount(epoch: Long): CompletableFuture<Unit> =
        withStore(epoch) { it?.clear() }.handle { _, failure ->
            synchronized(lock) {
                if (generation == epoch && failure != null) {
                    storageWarning = "Не удалось удалить сохранённый вход. При следующем запуске может открыться прежний аккаунт."
                }
            }
        }

    private fun expire(epoch: Long, observed: AccountTokens) = synchronized(lock) {
        if (generation == epoch && credentials === observed) {
            credentials = null
            pendingRecoveryKey = null
            if (remember) withStore(epoch) { it?.clear() }.exceptionally {
                synchronized(lock) { if (generation == epoch) storageWarning = STORAGE_WARNING }
                publish(epoch) { it }
                null
            }
            publish(epoch) { AccountState(error = "Сессия истекла. Выполните вход снова") }
        }
    }

    private fun <T> withStore(epoch: Long, action: (SecureSessionStore?) -> T): CompletableFuture<T> = synchronized(lock) {
        if (closed || generation != epoch) return@synchronized cancelled()
        vault?.submit(action) ?: CompletableFuture.completedFuture(action(null))
    }

    private fun requireCurrent(epoch: Long) {
        if (closed || generation != epoch) throw CancellationException("Account changed")
    }

    private fun publish(epoch: Long, update: (AccountState) -> AccountState) = dispatch {
        synchronized(lock) {
            if (!closed && generation == epoch) state = update(state).copy(storageWarning = storageWarning)
        }
    }

    private fun <T> cancelled(): CompletableFuture<T> = CompletableFuture.failedFuture(CancellationException("Account changed"))
    private fun safeFailure(error: Throwable): PlatformFailure = PlatformAccountApi.failure(error).let {
        it as? PlatformFailure ?: PlatformFailure(null, "Не удалось обработать ответ платформы")
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            begin(false)
            closed = true
            state = AccountState()
        }
        api.close()
        vault?.close()
    }

    companion object {
        private const val STORAGE_WARNING = "Не удалось сохранить вход на этом устройстве. После закрытия потребуется пароль."
        private fun onUi(action: () -> Unit) { Gdx.app?.postRunnable(action) ?: action() }
    }
}

/** Локальные операции сериализованы, включая удаление при выходе и освобождение блокировки при закрытии. */
private class SessionVault(private val factory: () -> SecureSessionStore?) : AutoCloseable {
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "account-secure-store").apply { isDaemon = true } }
    private val store = lazy(factory)
    @Volatile private var worker: Thread? = null

    fun <T> submit(action: (SecureSessionStore?) -> T): CompletableFuture<T> =
        CompletableFuture.supplyAsync({
            worker = Thread.currentThread()
            try { action(store.value) }
            catch (_: Exception) { throw PlatformFailure(null, "Не удалось обратиться к защищённому хранилищу ОС") }
        }, executor)

    override fun close() {
        executor.execute { if (store.isInitialized()) store.value?.close() }
        executor.shutdown()
        // Завершение future может само вызвать close на рабочем потоке.
        if (Thread.currentThread() !== worker) executor.awaitTermination(5, TimeUnit.SECONDS)
    }
}

