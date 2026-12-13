package org.mobachess.transport.platform

import org.mobachess.ClientBrand
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue
import com.badlogic.gdx.utils.JsonWriter
import java.io.StringWriter
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException

data class AccountIdentity(val playerId: String, val username: String, val sessionId: String,
                           val authMethod: String = "password")
data class AccountDeviceSession(
    val sessionId: String,
    val createdAt: Instant,
    val lastUsedAt: Instant,
    val expiresAt: Instant,
    val current: Boolean,
    val deviceName: String?
)

internal fun desktopDeviceName(
    osName: String = System.getProperty("os.name", ""),
    hostName: String? = System.getenv(if (osName.startsWith("Windows", ignoreCase = true)) "COMPUTERNAME" else "HOSTNAME")
): String {
    val system = when {
        osName.startsWith("Windows", ignoreCase = true) -> "Windows"
        osName.startsWith("Mac", ignoreCase = true) || osName.equals("Darwin", ignoreCase = true) -> "macOS"
        osName.equals("Linux", ignoreCase = true) -> "Linux"
        else -> osName.trim().takeIf { it.length in 1..40 && it.all { c -> c.isLetterOrDigit() || c in " .-_" } }
            ?: ClientBrand.NAME
    }
    val host = hostName?.takeIf { it.length in 1..(80 - system.length - 3) &&
        it.all { c -> c.isLetterOrDigit() || c in "-._" } }
    return if (host == null) system else "$system ($host)"
}

data class AccountStats(val playerId: String, val matches: Long, val wins: Long, val losses: Long, val draws: Long, val winRate: Double)
data class AccountMatchPlayer(val playerId: String, val side: String, val outcome: String)
data class AccountMatch(val matchId: String, val mode: String, val winner: String?, val reason: String,
                        val startedAt: String, val finishedAt: String, val players: List<AccountMatchPlayer>)

/** Билет непрозрачен: клиент не декодирует и не проверяет его подпись. */
class GameAdmission(val ticket: String, val expiresAt: String, val serverUrl: String, val playerId: String) {
    override fun toString() = "GameAdmission(playerId=$playerId, expiresAt=$expiresAt)"
}

class AccountTokens(val accessToken: String, val refreshToken: String, val expiresAt: Instant,
                    val refreshExpiresAt: String, val identity: AccountIdentity) {
    override fun toString() = "AccountTokens(identity=$identity)"
}

class RegisteredAccount(val tokens: AccountTokens, val recoveryKey: String)

class PlatformFailure(val status: Int?, message: String) : RuntimeException(message)
data class PlatformResponse(val status: Int, val body: String) {
    override fun toString() = "PlatformResponse(status=$status)"
}

interface PlatformHttpTransport : AutoCloseable {
    fun request(method: String, uri: URI, bearer: String?, body: String?): CompletableFuture<PlatformResponse>
    override fun close() {}
}

class JdkPlatformHttpTransport : PlatformHttpTransport {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NEVER).build()

    override fun request(method: String, uri: URI, bearer: String?, body: String?): CompletableFuture<PlatformResponse> {
        val request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).header("Accept", "application/json")
        bearer?.let { request.header("Authorization", "Bearer $it") }
        body?.let { request.header("Content-Type", "application/json") }
        request.method(method, body?.let(HttpRequest.BodyPublishers::ofString) ?: HttpRequest.BodyPublishers.noBody())
        return client.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString())
            .thenApply { PlatformResponse(it.statusCode(), it.body()) }
    }

    override fun close() { client.shutdownNow() }
}

/** Только HTTP-контракт платформы; никаких пользовательских токенов на диске. */
class PlatformAccountApi(val backendUrl: String, private val transport: PlatformHttpTransport = JdkPlatformHttpTransport(),
                         private val now: () -> Instant = Instant::now) : AutoCloseable {
    private val base = URI(backendUrl.trimEnd('/') + "/")

    init {
        require(base.scheme == "https" || (base.scheme == "http" && base.host in setOf("localhost", "127.0.0.1", "::1", "[::1]"))) {
            "Backend requires HTTPS (HTTP is allowed only on loopback)"
        }
        require(base.userInfo == null && base.query == null && base.fragment == null) { "Invalid backend URL" }
    }

    fun login(username: String, password: String) = credentials("login", username, password).thenApply(::tokens)
    fun playtest(code: String, attemptSecret: String): CompletableFuture<AccountTokens> =
        json("POST", "v1/auth/playtest", body = encode(mapOf(
            "code" to code, "attempt_secret" to attemptSecret, "device_name" to desktopDeviceName()
        ))).thenApply(::tokens)
    fun register(username: String, password: String): CompletableFuture<RegisteredAccount> =
        credentials("register", username, password).thenApply { RegisteredAccount(tokens(it), recoveryKey(it)) }

    private fun credentials(action: String, username: String, password: String): CompletableFuture<JsonValue> =
        json("POST", "v1/auth/$action", body = encode(mapOf(
            "username" to username, "password" to password, "device_name" to desktopDeviceName()
        )))

    fun recover(username: String, recoveryKey: String, newPassword: String): CompletableFuture<String> =
        json("POST", "v1/auth/recover", body = encode(mapOf(
            "username" to username, "recovery_key" to recoveryKey, "new_password" to newPassword
        ))).thenApply(::recoveryKey)

    fun rotateRecoveryKey(access: String, currentPassword: String): CompletableFuture<String> =
        json("POST", "v1/auth/recovery-key", access, encode(mapOf("current_password" to currentPassword)))
            .thenApply(::recoveryKey)

    private fun recoveryKey(value: JsonValue): String {
        val key = value.getString("recovery_key", "")
        if (!RECOVERY_KEY.matches(key)) throw PlatformFailure(null, "Платформа прислала некорректный ключ восстановления")
        return key
    }

    fun refresh(refresh: String): CompletableFuture<AccountTokens> =
        json("POST", "v1/auth/refresh", body = encode(mapOf("refresh_token" to refresh))).thenApply(::tokens)

    fun logout(refresh: String): CompletableFuture<Unit> =
        request("POST", "v1/auth/logout", body = encode(mapOf("refresh_token" to refresh))).thenApply { Unit }

    fun listSessions(access: String): CompletableFuture<List<AccountDeviceSession>> =
        json("GET", "v1/auth/sessions", access).thenApply { rows ->
            check(rows.isArray) { "Invalid sessions response" }
            rows.map { row ->
                AccountDeviceSession(
                    row.getString("session_id"), Instant.parse(row.getString("created_at")),
                    Instant.parse(row.getString("last_used_at")), Instant.parse(row.getString("expires_at")),
                    row.getBoolean("current"), row.getString("device_name", null)
                )
            }
        }

    fun revokeSession(access: String, sessionId: String): CompletableFuture<Unit> {
        val id = UUID.fromString(sessionId)
        require(id.toString().equals(sessionId, ignoreCase = true)) { "Invalid session ID" }
        return request("DELETE", "v1/auth/sessions/$id", access).thenApply { Unit }
    }

    fun logoutAll(access: String): CompletableFuture<Unit> =
        request("POST", "v1/auth/logout-all", access).thenApply { Unit }

    fun profile(access: String): CompletableFuture<AccountIdentity> = json("GET", "v1/me", access).thenApply(::identity)
    fun stats(access: String): CompletableFuture<AccountStats> = json("GET", "v1/me/stats", access).thenApply {
        AccountStats(it.getString("player_id"), it.getLong("matches"), it.getLong("wins"), it.getLong("losses"),
            it.getLong("draws"), it.getDouble("win_rate"))
    }

    fun history(access: String, limit: Int = 20, offset: Int = 0): CompletableFuture<List<AccountMatch>> {
        require(limit in 1..100 && offset in 0..100_000) { "Invalid history pagination" }
        return json("GET", "v1/me/matches?limit=$limit&offset=$offset", access).thenApply { rows ->
            check(rows.isArray) { "Invalid history response" }
            rows.map { row -> AccountMatch(row.getString("match_id"), row.getString("mode"),
                row.getString("winner", null), row.getString("reason"), row.getString("started_at"), row.getString("finished_at"),
                row.get("players").map { AccountMatchPlayer(it.getString("player_id"), it.getString("side"), it.getString("outcome")) }) }
        }
    }

    fun social(access: String): CompletableFuture<SocialSnapshot> =
        json("GET", "v1/social", access).thenApply(::parseSocialSnapshot)

    fun presence(access: String, status: String) = socialChange("PUT", "presence", access, mapOf("status" to status))
    fun addFriend(access: String, username: String) =
        socialChange("POST", "friend-requests", access, mapOf("username" to username))
    fun acceptFriend(access: String, id: String) = socialChange("POST", "friend-requests/${UUID.fromString(id)}/accept", access)
    fun cancelFriendRequest(access: String, id: String) = socialChange("DELETE", "friend-requests/${UUID.fromString(id)}", access)
    fun removeFriend(access: String, id: String) = socialChange("DELETE", "friends/${UUID.fromString(id)}", access)
    fun inviteFriend(access: String, playerId: String) =
        socialChange("POST", "match-invites", access, mapOf("player_id" to playerId))
    fun acceptInvite(access: String, id: String) = socialChange("POST", "match-invites/${UUID.fromString(id)}/accept", access)
    fun cancelInvite(access: String, id: String) = socialChange("DELETE", "match-invites/${UUID.fromString(id)}", access)

    private fun socialChange(method: String, path: String, access: String, fields: Map<String, String>? = null) =
        request(method, "v1/social/$path", access, fields?.let(::encode)).thenApply { Unit }

    fun sandboxTicket(access: String): CompletableFuture<GameAdmission> = gameTicket(access, "v1/game-access/sandbox/ticket")
    fun ticket(access: String): CompletableFuture<GameAdmission> = gameTicket(access, "v1/game-access/ticket")
    fun inviteTicket(access: String, id: String): CompletableFuture<GameAdmission> =
        gameTicket(access, "v1/game-access/invites/${UUID.fromString(id)}/ticket")

    private fun gameTicket(access: String, path: String): CompletableFuture<GameAdmission> = json("POST", path, access, "{}").thenApply {
        val server = URI(it.getString("server_url"))
        require(server.scheme == "wss" && server.userInfo == null) { "Invalid game server URL" }
        GameAdmission(it.getString("ticket"), it.getString("expires_at"), server.toString(), it.getString("player_id"))
    }

    private fun identity(value: JsonValue) = AccountIdentity(value.getString("player_id"), value.getString("username"),
        value.getString("session_id"), value.getString("auth_method", "password"))
    private fun tokens(value: JsonValue): AccountTokens = AccountTokens(value.getString("access_token"), value.getString("refresh_token"),
        now().plusSeconds(value.getLong("expires_in")), value.getString("refresh_expires_at"), identity(value))

    private fun json(method: String, path: String, access: String? = null, body: String? = null): CompletableFuture<JsonValue> =
        request(method, path, access, body).thenApply {
            try { JsonReader().parse(it.body) }
            catch (_: Exception) { throw PlatformFailure(null, "Некорректный ответ платформы") }
        }

    private fun request(method: String, path: String, access: String? = null, body: String? = null): CompletableFuture<PlatformResponse> {
        val future = try { transport.request(method, base.resolve(path), access, body) }
        catch (_: Exception) { return CompletableFuture.failedFuture(PlatformFailure(null, "Платформа недоступна. Проверьте соединение")) }
        return future.handle { response, failure ->
            if (failure != null) throw PlatformFailure(null, "Платформа недоступна. Проверьте соединение")
            if (response.status !in 200..299 && (path.startsWith("v1/social") || path.startsWith("v1/game-access/invites/"))) {
                throw PlatformFailure(response.status, socialError(response))
            }
            if (response.status !in 200..299) throw PlatformFailure(response.status, when (response.status) {
                401, 403, 404, 409, 422 -> if (path == "v1/auth/playtest") playtestError(response) else when (response.status) {
                    401 -> if (path == "v1/auth/recover") "Проверьте имя игрока и ключ восстановления" else "Сессия истекла или данные входа неверны"
                    403 -> if (path == "v1/auth/recovery-key") "Проверьте текущий пароль" else "Доступ запрещён"
                    404 -> if (path.startsWith("v1/auth/sessions/")) "Сессия не найдена. Обновите список." else "Ошибка платформы (404)"
                    409 -> "Это имя пользователя уже занято"
                    else -> "Проверьте имя и пароль: имя 3–32 латинских символа, цифры или _, пароль 12–128 символов"
                }
                429 -> "Слишком много запросов. Повторите позже"
                503 -> "Платформа временно недоступна"
                else -> "Ошибка платформы (${response.status})"
            })
            response
        }
    }

    override fun close() = transport.close()

    companion object {
        private fun playtestError(response: PlatformResponse): String {
            val detail = runCatching { JsonReader().parse(response.body).getString("detail", "") }.getOrNull()
            return when (detail) {
                "code_already_used" -> "Код уже использован. Получите код повторного входа командой /login у Telegram-бота."
                "code_expired" -> "Код входа истёк. Получите новый командой /login у Telegram-бота."
                "playtest_not_started" -> "Плейтест ещё не начался. Проверьте дату в Telegram-боте."
                "playtest_ended" -> "Этот плейтест завершён. Следите за следующими этапами в Telegram."
                else -> if (response.status == 404) "Плейтест сейчас недоступен. Попробуйте позже."
                    else "Проверьте ключ плейтеста или одноразовый код входа."
            }
        }

        private fun socialError(response: PlatformResponse): String {
            val detail = runCatching { JsonReader().parse(response.body).getString("detail", "") }.getOrNull()
            return when (detail) {
                "player_not_found" -> "Игрок с таким именем не найден."
                "request_not_found" -> "Заявка больше недоступна."
                "invite_not_found", "invite_expired" -> "Приглашение больше не действует."
                "friend_not_found", "not_friends" -> "Игрока больше нет в списке друзей."
                "self_not_allowed" -> "Укажите имя другого игрока."
                "already_friends" -> "Этот игрок уже у вас в друзьях."
                "request_pending" -> "Заявка в друзья уже отправлена."
                "invite_pending" -> "У вас уже есть приглашение в этот матч."
                "invite_not_accepted" -> "Для начала матча друг должен принять приглашение."
                "player_busy" -> "У одного из игроков уже есть принятый вызов."
                else -> when (response.status) {
                    401 -> "Сессия истекла. Войдите в аккаунт."
                    403 -> "Это действие недоступно для вашего аккаунта."
                    404, 409 -> "Данные изменились. Обновите список."
                    422 -> "Проверьте введённые данные."
                    429 -> "Подождите немного, прежде чем отправить новый запрос."
                    else -> "Не удалось связаться с платформой (${response.status})."
                }
            }
        }

        private val RECOVERY_KEY = Regex("[A-Za-z0-9_-]{43}")
        fun failure(error: Throwable): Throwable {
            var cause = error
            while (cause is CompletionException && cause.cause != null) cause = cause.cause!!
            return cause
        }
        private fun encode(fields: Map<String, String>): String {
            val output = StringWriter()
            JsonWriter(output).apply {
                setOutputType(JsonWriter.OutputType.json)
                `object`(); fields.forEach { (key, value) -> set(key, value) }; pop(); close()
            }
            return output.toString()
        }
    }
}
