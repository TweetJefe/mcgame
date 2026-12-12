package org.mobachess.session.online

import org.mobachess.match.state.ClientDraftState
import org.mobachess.match.state.ClientDraftReducer
import org.mobachess.match.state.OnlineDraftPhase
import org.mobachess.match.state.OnlineDraftActionKind
import org.mobachess.transport.game.DraftCommands
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.ClientStateReducer
import org.mobachess.match.state.OnlineSide
import org.mobachess.match.state.OnlineSquare
import org.mobachess.transport.game.ItemCommands
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.GameWebSocketClient
import org.mobachess.transport.game.OnlineGameTransport
import org.mobachess.transport.platform.GameAdmission
import org.mobachess.transport.platform.PlatformAccountApi
import org.mobachess.transport.platform.PlatformFailure
import java.util.UUID
import java.util.concurrent.CompletableFuture

data class OnlineMoveReceipt(val requestId: String, val accepted: Boolean, val code: String)

enum class OnlineMatchPhase { WAITING, DRAFT, MATCH, CANCELLED }
enum class OnlineConnectionPhase { CONNECTING, CONNECTED, RETRYING, FAILED, CLOSED }
data class OnlineDraftPresence(val connected: Boolean, val reconnectRemainingMs: Long?)
data class OnlineDraftCancellation(val reason: String, val playerSide: org.mobachess.match.state.OnlineSide, val version: Long)
enum class OnlineCompletionStatus { BACKEND_CONFIRMED, PENDING, BLOCKED, UNAVAILABLE, LOCAL_ONLY, UNKNOWN }
data class OnlineMatchStart(val side: org.mobachess.match.state.OnlineSide, val rulesScope: String, val draftVersion: Long?)

/** Владелец сессии вызывает dispatch на потоке UI (в LibGDX — postRunnable). */
class OnlineGameSession(private val url: String, private val ticket: String, private val dispatch: (() -> Unit) -> Unit,
    private val retryScheduler: OnlineRetryScheduler = BackgroundRetryScheduler(),
    private val createTransport: ((GameServerMessage) -> Unit, (String) -> Unit) -> OnlineGameTransport = ::GameWebSocketClient,
    private val ticketSupplier: (() -> CompletableFuture<GameAdmission>)? = null,
    private val resumeTicketSupplier: (() -> CompletableFuture<GameAdmission>)? = null,
    val sandbox: Boolean = false) : AutoCloseable {
    constructor(dispatch: (() -> Unit) -> Unit, ticketSupplier: () -> CompletableFuture<GameAdmission>, sandbox: Boolean = false) :
        this("", "", dispatch, ticketSupplier = ticketSupplier, sandbox = sandbox)
    constructor(dispatch: (() -> Unit) -> Unit, ticketSupplier: () -> CompletableFuture<GameAdmission>,
                resumeTicketSupplier: () -> CompletableFuture<GameAdmission>, onMatchFound: (() -> Unit)? = null) :
        this("", "", dispatch, ticketSupplier = ticketSupplier, resumeTicketSupplier = resumeTicketSupplier) {
            this.onMatchFound = onMatchFound
        }
    private var onMatchFound: (() -> Unit)? = null

    // Обрабатываем подтверждения на UI-потоке даже при свёрнутом окне, независимо от отрисовки.
    var onYourTurn: (() -> Unit)? = null
    private var announcedDraftStep = -1

    private fun announceDraftTurn() {
        val draft = draftState ?: return
        if (draftPaused || draftResignPending || draft.phase != OnlineDraftPhase.SELECTION ||
            draft.expected?.side != draft.viewerSide || draft.step == announcedDraftStep) return
        announcedDraftStep = draft.step
        onYourTurn?.invoke()
    }

    var playerNames: Map<OnlineSide, String> = emptyMap(); private set
    val opponentName: String? get() {
        val viewer = state?.viewerSide ?: draftState?.viewerSide ?: matchStart?.side ?: return null
        return playerNames[OnlineSide.entries.first { it != viewer }]
    }
    private fun readPlayerNames(payload: com.badlogic.gdx.utils.JsonValue) {
        payload.get("player_names")?.let { names ->
            playerNames = java.util.Map.copyOf(OnlineSide.entries.mapNotNull { side ->
                names.getString(side.name, null)?.takeIf { it.isNotBlank() }?.let { side to it }
            }.toMap())
        }
    }
    var sandboxState: org.mobachess.match.state.ClientSandboxState? = null; private set
    var state: ClientGameState? = null; private set
    var draftState: ClientDraftState? = null; private set
    var matchPhase = OnlineMatchPhase.WAITING; private set
    private val presence = mutableMapOf<org.mobachess.match.state.OnlineSide, OnlineDraftPresence>()
    val draftPresence: Map<org.mobachess.match.state.OnlineSide, OnlineDraftPresence> get() = java.util.Map.copyOf(presence)
    private var draftSnapshotReady = false
    val draftPaused: Boolean get() = matchPhase == OnlineMatchPhase.DRAFT &&
        (!connected || !draftSnapshotReady || OnlineSide.entries.any { presence[it]?.connected != true })
    var draftError: String? = null; private set
    var draftCancellation: OnlineDraftCancellation? = null; private set
    var draftResignPending = false; private set
    private var draftResignRequest: String? = null
    var matchStart: OnlineMatchStart? = null; private set
    var status = "Подключение…"; private set
    var connected = false; private set
    var connectionPhase = OnlineConnectionPhase.CONNECTING; private set
    val sightPulses = org.mobachess.presentation.animation.OnlineSightPulseTimeline()
    val goldIncome = org.mobachess.presentation.animation.OnlineGoldIncomeTimeline()
    val bountyCoins = org.mobachess.presentation.animation.OnlineBountyCoinTimeline()
    val movements = org.mobachess.presentation.animation.OnlineMoveTimeline()
    val boardSounds = org.mobachess.presentation.animation.OnlineBoardSoundTimeline()
    val rootConsumption = org.mobachess.presentation.animation.GinsengRootAnimation()
    val visuals = org.mobachess.presentation.animation.OnlineAbilityTimeline()
    var destroyingSight = false; private set
    var selectedItemSlot: Int? = null; private set
    var selectedAbility: String? = null; private set
    var selectedBorrowed = false; private set
    var selectedTarget: OnlineSquare? = null; private set
    var selectedPiece: Int? = null; private set
    var targets: List<OnlineSquare> = emptyList(); private set
    private var targetRequest: String? = null
    val targetsPending: Boolean get() = targetRequest != null
    private var moveRequest: String? = null
    var moveReceipt: OnlineMoveReceipt? = null; private set
    private var matchId: String? = null
    val currentMatchId: String? get() = matchId
    private var transport: OnlineGameTransport? = null
    private var generation = 0
    private var disposed = false
    private val retryPolicy = OnlineRetryPolicy()
    private var retryTask: AutoCloseable? = null
    private data class PendingCommand(val requestId: String, val matchId: String, val version: Long,
        val type: String, val appliedVersion: Long? = null) {
        fun matches(message: GameServerMessage) = requestId == message.requestId && matchId == message.matchId
        fun accepted(message: GameServerMessage) = copy(appliedVersion =
            message.payload.getLong("applied_version", message.version ?: (version + 1)))
        fun confirmed(current: ClientGameState?) = current != null && current.matchId == matchId &&
            appliedVersion?.let { current.version >= it } == true
    }
    private var pendingBuy: PendingCommand? = null
    val buyPending: Boolean get() = pendingBuy != null
    var purchaseError: String? = null; private set
    private var pendingSandboxEdit: PendingCommand? = null
    val sandboxEditorPending: Boolean get() = pendingSandboxEdit != null
    var sandboxEditorStatus: String? = null; private set
    var storageStatus: String? = null; private set
    var completionStatus: OnlineCompletionStatus? = null; private set

    fun connect() { retryPolicy.reset(); connectAttempt() }
    private fun connectAttempt() {
        if (disposed || draftCancellation != null) return
        interruptSandboxEdit()
        connectionPhase = OnlineConnectionPhase.CONNECTING
        retryTask?.close(); retryTask = null
        presence.clear(); draftSnapshotReady = false; draftError = null
        moveRequest = null; moveReceipt = null
        val attempt = ++generation
        transport?.close(); visuals.reset(); movements.reset(); boardSounds.reset(); bountyCoins.reset(); goldIncome.reset(); sightPulses.reset(); rootConsumption.reset(); connected = false; pendingBuy = null; clearSelection(); status = "Подключение…"
        fun deliver(action: () -> Unit) = dispatch {
            if (!disposed && generation == attempt) {
                try { action() } catch (error: Exception) { disconnected("Invalid server message: ${error.message}") }
            }
        }
        fun open(endpoint: String, admission: String) {
            val next = createTransport({ message -> deliver { receive(message) } }, { error -> deliver { disconnected(error) } })
            transport = next
            try {
                next.connect(endpoint) {
                    // onOpen приходит с сетевого потока и может опоздать после close/reconnect.
                    deliver { next.send(GameProtocol.encode("Authenticate", payload = mapOf("ticket" to admission))) }
                }
            } catch (_: Exception) { next.close(); disconnected("Не удалось войти в матч") }
        }
        val supplier = if (matchId != null) resumeTicketSupplier ?: ticketSupplier else ticketSupplier
        if (supplier == null) open(url, ticket)
        else {
            status = "Получение игрового билета…"
            val admission = try { supplier() } catch (error: Exception) { CompletableFuture.failedFuture(error) }
            admission.whenComplete { fresh, failure -> deliver {
                if (failure == null) open(fresh.serverUrl, fresh.ticket)
                else {
                    val error = PlatformAccountApi.failure(failure)
                    if (error is PlatformFailure && error.status == 401) {
                        connectionPhase = OnlineConnectionPhase.FAILED
                        status = "Выполните вход в аккаунт для игры"
                    }
                    else if (error is PlatformFailure && error.status in listOf(403, 404, 409)) {
                        connectionPhase = OnlineConnectionPhase.FAILED
                        status = error.message ?: "Приглашение больше не действует"
                    } else disconnected("Не удалось получить игровой билет")
                }
            } }
        }
    }
    private fun receive(message: GameServerMessage) {
        if (draftCancellation != null) return
        when (message.type) {
            "Authenticated" -> {
                connectionPhase = OnlineConnectionPhase.CONNECTED
                retryPolicy.reset(); connected = true; status = "Поиск соперника…"
                if (sandbox) {
                    status = "Открытие песочницы…"
                    transport?.send(GameProtocol.encode("SandboxJoin"))
                } else {
                    if (matchId == null) matchId = message.payload.getString("active_match_id", null)?.takeIf { it.isNotBlank() }
                    if (matchId == null) send("QueueJoin", mapOf("mode" to "MOBA")) else send("ResumeMatch")
                }
            }
            "MatchFound" -> {
                val id = requireNotNull(message.matchId)
                if (id != matchId) {
                    announcedDraftStep = -1
                    playerNames = emptyMap()
                    presence.clear()
                    draftSnapshotReady = false
                    draftError = null
                    draftResignPending = false
                    draftResignRequest = null
                    state = null
                    draftState = null
                    matchStart = null
                    storageStatus = null
                    completionStatus = null
                    pendingBuy = null
                    purchaseError = null
                    clearSelection()
                    visuals.reset()
                    movements.reset()
                    boardSounds.reset()
                    bountyCoins.reset()
                    goldIncome.reset()
                    sightPulses.reset()
                    rootConsumption.reset()
                }
                matchId = id
                onMatchFound?.let { complete ->
                    onMatchFound = null
                    complete()
                }
                if (state == null && matchStart == null) matchPhase = if (message.payload.getString("phase", "MATCH") == "MATCH") OnlineMatchPhase.MATCH else OnlineMatchPhase.DRAFT
                status = if (matchPhase == OnlineMatchPhase.DRAFT) "Матч найден; ожидание драфта…" else "Матч найден; ожидание снимка…"
            }
            "DraftPresence" -> {
                if (message.matchId != matchId || matchPhase != OnlineMatchPhase.DRAFT) return
                val side = org.mobachess.match.state.OnlineSide.valueOf(message.payload.getString("player_side"))
                presence[side] = OnlineDraftPresence(message.payload.getBoolean("connected"),
                    message.payload.get("reconnect_remaining_ms")?.takeUnless { it.isNull }?.asLong())
                announceDraftTurn()
            }
            "MatchCancelled" -> {
                if (message.matchId != matchId || state != null) return
                val version = message.version ?: return
                if (version <= (draftState?.version ?: -1L)) return
                draftCancellation = OnlineDraftCancellation(message.payload.getString("reason"),
                    org.mobachess.match.state.OnlineSide.valueOf(message.payload.getString("player_side")), version)
                matchPhase = OnlineMatchPhase.CANCELLED
                draftResignPending = false; draftResignRequest = null; clearSelection()
                retryTask?.close(); retryTask = null
                status = if (draftCancellation!!.reason == "DRAFT_RESIGNED_PENALTY") {
                    if (draftCancellation!!.playerSide == draftState?.viewerSide)
                        "Повторный выход из драфта. Вам засчитано поражение."
                    else "Соперник повторно покинул драфт. Вам засчитана победа."
                } else if (draftCancellation!!.reason == "RECONNECT_TIMEOUT")
                    "Драфт отменён: игрок не вернулся вовремя. Поражение не засчитывается."
                else "Драфт отменён: игрок покинул драфт. Поражение не засчитывается."
            }
            "DraftSnapshot" -> {
                val id = requireNotNull(message.matchId)
                if ((matchId != null && id != matchId) || matchPhase == OnlineMatchPhase.MATCH) return
                matchId = id
                val incoming = ClientDraftState.decode(id, requireNotNull(message.version), message.payload)
                if (incoming.version >= (draftState?.version ?: -1L)) {
                    draftSnapshotReady = true
                    readPlayerNames(message.payload)
                }
                if (incoming.version > (draftState?.version ?: -1L)) draftError = null
                draftState = ClientDraftReducer.apply(draftState, incoming)
                matchPhase = OnlineMatchPhase.DRAFT
                clearSelection()
                status = "Драфт: ${draftState!!.phase} • шаг ${draftState!!.step}"
                announceDraftTurn()
            }
            "MatchStarted" -> {
                val id = requireNotNull(message.matchId)
                if (matchId != null && id != matchId) return
                matchId = id
                matchStart = OnlineMatchStart(org.mobachess.match.state.OnlineSide.valueOf(message.payload.getString("side")),
                    message.payload.getString("rules_scope"), message.payload.get("draft_version")?.takeUnless { it.isNull }?.asLong())
                matchPhase = OnlineMatchPhase.MATCH
                status = "Матч начат; ожидание игрового снимка…"
            }
            "Snapshot" -> {
                if (matchPhase == OnlineMatchPhase.DRAFT) return
                val id = requireNotNull(message.matchId)
                if (matchId != null && id != matchId) return
                matchId = id
                val incoming = ClientGameState.decode(id, requireNotNull(message.version), message.payload)
                val oldVersion = state?.version
                if (oldVersion == null || incoming.version >= oldVersion) {
                    readPlayerNames(message.payload)
                    message.payload.getString("result_storage", null)?.let { storage(it, message.payload.getString("delivery_state", null)) }
                }
                val previous = state
                val confirmed = ClientStateReducer.apply(previous, incoming).state
                visuals.accept(previous, confirmed)
                movements.accept(previous, confirmed)
                boardSounds.accept(previous, confirmed, movements)
                rootConsumption.accept(previous, confirmed)
                bountyCoins.accept(previous, confirmed)
                goldIncome.accept(previous, confirmed)
                sightPulses.accept(previous, confirmed)
                if (sandbox && incoming.version >= (previous?.version ?: -1L)) {
                    sandboxState = org.mobachess.match.state.ClientSandboxState.decode(message.payload.get("sandbox"))
                }
                state = confirmed
                pendingBuy?.let { pending ->
                    if (pending.confirmed(confirmed)) pendingBuy = null
                }
                confirmSandboxEdit()
                matchPhase = OnlineMatchPhase.MATCH
                if (oldVersion != state?.version) clearSelection()
                status = sandboxEditorStatus ?: if (state!!.outcome.finished) "Матч завершён: ${state!!.outcome.reason}" else "Состояние игры обновлено"
                if (!sandbox && connected && confirmed.phase == "ACTIVE" && !confirmed.outcome.finished &&
                    confirmed.activeSide == confirmed.viewerSide && previous?.turnNumber != confirmed.turnNumber) {
                    onYourTurn?.invoke()
                }
            }
            "SightTargets" -> {
                if (targetRequest == null) return
                if (!destroyingSight || message.matchId != matchId || message.version != state?.version ||
                    message.requestId != targetRequest || message.payload.getInt("piece_id") != selectedPiece) return
                targets = java.util.List.copyOf(message.payload.get("targets").map { OnlineSquare(it.getInt("row"), it.getInt("column")) })
                targetRequest = null
            }
            "ItemTargets" -> {
                if (targetRequest == null) return
                val slot = selectedItemSlot ?: return
                if (message.matchId != matchId || message.version != state?.version || message.requestId != targetRequest ||
                    message.payload.getInt("piece_id") != selectedPiece || message.payload.getInt("slot") != slot) return
                targets = java.util.List.copyOf(message.payload.get("targets").map { OnlineSquare(it.getInt("row"), it.getInt("column")) })
                targetRequest = null
            }
            "Targets", "AbilityTargets" -> {
                if (targetRequest == null) return
                if (selectedItemSlot != null || destroyingSight) return
                if ((message.type == "AbilityTargets") != (selectedAbility != null)) return
                if (selectedAbility != null && message.payload.getString("ability_id", null) != selectedAbility) return
                if (selectedAbility != null && message.payload.getBoolean("borrowed", false) != selectedBorrowed) return
                val queriedTarget = message.payload.get("target")?.takeUnless { it.isNull }?.let { OnlineSquare(it.getInt("row"), it.getInt("column")) }
                if (selectedAbility != null && queriedTarget != selectedTarget) return
                if (message.matchId != matchId || message.version != state?.version || message.requestId != targetRequest) return
                if (message.payload.getInt("piece_id") != selectedPiece) return
                targets = java.util.List.copyOf(message.payload.get(if (selectedTarget == null) "targets" else "destinations").map { OnlineSquare(it.getInt("row"), it.getInt("column")) })
                targetRequest = null
            }
            "CommandResult" -> {
                val accepted = message.payload.getBoolean("accepted")
                if (matchPhase == OnlineMatchPhase.DRAFT && message.matchId == matchId) {
                    draftError = if (accepted) null else "Отклонено: ${message.payload.getString("code", "COMMAND_REJECTED")}"
                }
                if (message.requestId == draftResignRequest && !accepted) {
                    draftResignPending = false; draftResignRequest = null
                }
                if(message.requestId != null && message.requestId == moveRequest) {
                    moveReceipt = OnlineMoveReceipt(message.requestId,accepted,message.payload.getString("code","UNKNOWN"))
                }
                pendingBuy?.takeIf { it.matches(message) }?.let { pending ->
                    if (!accepted) {
                        purchaseError = message.payload.getString("code", "COMMAND_REJECTED")
                        pendingBuy = null
                    } else {
                        val applied = pending.accepted(message)
                        pendingBuy = if (applied.confirmed(state)) null else applied
                    }
                }
                pendingSandboxEdit?.takeIf { it.matches(message) }?.let { pending ->
                    if (accepted) {
                        pendingSandboxEdit = pending.accepted(message)
                        confirmSandboxEdit()
                    } else {
                        pendingSandboxEdit = null
                        sandboxEditorStatus = "${sandboxEditFailure(pending.type)}: ${message.payload.getString("code", "COMMAND_REJECTED")}"
                    }
                }
                status = sandboxEditorStatus ?: if (accepted) "Команда принята" else "Отклонено: ${message.payload.getString("code")}"
            }
            "StorageStatus" -> {
                if (message.matchId != matchId) return
                storage(message.payload.getString("storage", "UNKNOWN"), message.payload.getString("delivery_state", null))
            }
            "ProtocolError" -> {
                interruptSandboxEdit()
                connectionPhase = OnlineConnectionPhase.FAILED; generation++
                retryTask?.close(); retryTask = null; connected = false; pendingBuy = null; clearSelection()
                status = "ProtocolError: ${message.payload.getString("code", "UNKNOWN")}"; transport?.close()
            }
            "Error" -> {
                val code = message.payload.getString("code", "UNKNOWN")
                status = "Ошибка игры: $code"
                pendingBuy?.takeIf { it.matches(message) }?.let {
                    pendingBuy = null
                    purchaseError = code
                }
                pendingSandboxEdit?.takeIf { it.matches(message) }?.let {
                    pendingSandboxEdit = null
                    sandboxEditorStatus = status
                }
                if (matchId == null) { connectionPhase = OnlineConnectionPhase.FAILED; generation++ }
                if (matchPhase == OnlineMatchPhase.DRAFT && (message.matchId == null || message.matchId == matchId)) {
                    draftError = status
                    if (message.requestId == null || message.requestId == draftResignRequest) {
                        draftResignPending = false; draftResignRequest = null
                    }
                }
            }
        }
    }
    private fun storage(value: String, delivery: String? = null) {
        val name = if (value == "BACKEND_CONFIRMED" || value == "UNAVAILABLE") value else when (delivery) {
            "CONFIRMED" -> "BACKEND_CONFIRMED"
            "PENDING", "BLOCKED" -> delivery
            else -> value
        }
        if (completionStatus == OnlineCompletionStatus.BACKEND_CONFIRMED && name != "UNAVAILABLE") return
        completionStatus = OnlineCompletionStatus.entries.firstOrNull { it.name == name } ?: OnlineCompletionStatus.UNKNOWN
        storageStatus = when (completionStatus) {
            OnlineCompletionStatus.BACKEND_CONFIRMED -> "Результат подтверждён платформой"
            OnlineCompletionStatus.PENDING -> "Результат ожидает подтверждения платформой"
            OnlineCompletionStatus.BLOCKED -> "Платформа отклонила сохранение результата"
            OnlineCompletionStatus.UNAVAILABLE -> "Сохранение результата недоступно; платформа не подтверждена"
            OnlineCompletionStatus.LOCAL_ONLY -> "Результат сохранён только локально (LOCAL_ONLY), backend не подтверждён"
            else -> "Подтверждение результата платформой неизвестно"
        }
    }
    private fun disconnected(error: String) {
        boardSounds.reset()
        interruptSandboxEdit()
        connected = false; pendingBuy = null; draftResignPending = false; draftResignRequest = null; clearSelection()
        if (disposed || draftCancellation != null || retryTask != null || connectionPhase == OnlineConnectionPhase.FAILED) return
        val delay = retryPolicy.nextDelay(error)
        if (delay == null) {
            connectionPhase = OnlineConnectionPhase.FAILED
            generation++
            val reason = when {
                error.startsWith("Invalid server message") || "(4400)" in error -> "Ошибка данных матча"
                "(4401)" in error -> "Войдите в игру снова"
                "(4409)" in error -> "Активно другое подключение"
                else -> "Связь потеряна"
            }
            status = "$reason. Автовосстановление остановлено"
            return
        }
        connectionPhase = OnlineConnectionPhase.RETRYING
        status = "Связь потеряна. Повторная попытка через $delay сек…"
        val attempt = generation
        retryTask = retryScheduler.schedule(delay) {
            dispatch { if (!disposed && generation == attempt) connectAttempt() }
        }
    }
    fun banHero(heroId: String): Boolean = selectDraftHero("DraftBan", OnlineDraftActionKind.BAN, heroId)
    fun pickHero(heroId: String): Boolean = selectDraftHero("DraftPick", OnlineDraftActionKind.PICK, heroId)
    fun canDraftChoose(heroId: String): Boolean {
        val draft = draftState ?: return false
        return connected && !draftPaused && !draftResignPending && matchPhase == OnlineMatchPhase.DRAFT && draft.phase == OnlineDraftPhase.SELECTION &&
            draft.expected?.side == draft.viewerSide && heroId in draft.availableHeroes
    }
    private fun selectDraftHero(type: String, kind: OnlineDraftActionKind, heroId: String): Boolean {
        val draft = draftState ?: return false
        if (!connected || draftPaused || draftResignPending || matchPhase != OnlineMatchPhase.DRAFT || draft.phase != OnlineDraftPhase.SELECTION ||
            draft.expected?.side != draft.viewerSide || draft.expected?.kind != kind || heroId !in draft.availableHeroes) return false
        draftError = null
        send(type, DraftCommands.hero(heroId), expectedVersion = draft.version)
        return true
    }
    fun placeHero(heroId: String, square: OnlineSquare): Boolean {
        val draft = draftState ?: return false
        if (!connected || draftPaused || draftResignPending || matchPhase != OnlineMatchPhase.DRAFT || draft.phase != OnlineDraftPhase.PREPARATION ||
            heroId !in draft.rosters[draft.viewerSide].orEmpty() || square !in draft.placementTargets[heroId].orEmpty()) return false
        draftError = null
        send("PlaceHero", DraftCommands.placement(heroId, square), expectedVersion = draft.version)
        return true
    }
    fun clearHeroPlacement(heroId: String): Boolean {
        val draft = draftState ?: return false
        if (!connected || draftPaused || draftResignPending || matchPhase != OnlineMatchPhase.DRAFT || draft.phase != OnlineDraftPhase.PREPARATION ||
            draft.assignments.none { it.heroId == heroId && it.side == draft.viewerSide }) return false
        draftError = null
        send("ClearHeroPlacement", DraftCommands.hero(heroId), expectedVersion = draft.version)
        return true
    }
    fun select(pieceId: Int) {
        if (!connected) return
        val current = state ?: return
        val piece = current.pieces.firstOrNull { it.id == pieceId } ?: return
        clearSelection()
        selectedPiece = pieceId
        if (piece.side != current.viewerSide) return
        targetRequest = UUID.randomUUID().toString()
        send("GetTargets", mapOf("piece_id" to pieceId), targetRequest!!)
    }
    fun selectAbility(abilityId: String, borrowed: Boolean = false) {
        val piece = state?.pieces?.firstOrNull { it.id == selectedPiece } ?: return
        if (piece.side != state?.viewerSide) return
        val ability = piece.abilities.firstOrNull { it.id == abilityId && it.borrowed == borrowed } ?: return
        if (!connected || !ability.available || ability.selection !in setOf("SQUARE", "NONE", "TARGET_AND_DESTINATION")) return
        destroyingSight = false
        selectedItemSlot = null
        selectedAbility = ability.id; selectedBorrowed = borrowed; selectedTarget = null; targets = emptyList()
        if (ability.selection == "NONE") { targetRequest = null; cast(); return }
        queryAbilityTargets()
    }
    private fun queryAbilityTargets() {
        val piece = selectedPiece ?: return
        val ability = selectedAbility ?: return
        targetRequest = UUID.randomUUID().toString()
        val payload = mutableMapOf<String, Any>("piece_id" to piece, "ability_id" to ability, "borrowed" to selectedBorrowed)
        selectedTarget?.let { payload["target"] = mapOf("row" to it.row, "column" to it.column) }
        send("GetAbilityTargets", payload, targetRequest!!)
    }
    /** Выбор стадии задаёт серверная метаинформация; геометрия на клиенте не вычисляется. */
    fun chooseAbilitySquare(square: OnlineSquare) {
        val ability = state?.pieces?.firstOrNull { it.id == selectedPiece }?.abilities
            ?.firstOrNull { it.id == selectedAbility && it.borrowed == selectedBorrowed } ?: return
        if (!connected || square !in targets) return
        if (ability.selection == "TARGET_AND_DESTINATION") {
            if (selectedTarget == null) { selectedTarget = square; targets = emptyList(); queryAbilityTargets() }
            else cast(selectedTarget, square)
        } else cast(square)
    }
    fun cast(target: OnlineSquare? = null, destination: OnlineSquare? = null) {
        val piece = selectedPiece ?: return
        val ability = selectedAbility ?: return
        val current = state ?: return
        val actor = current.pieces.firstOrNull { it.id == piece && it.side == current.viewerSide } ?: return
        val metadata = actor.abilities.firstOrNull { it.id == ability && it.borrowed == selectedBorrowed } ?: return
        if (!connected || !metadata.available) return
        if (metadata.selection == "SQUARE" && (target == null || target !in targets)) return
        if (metadata.selection == "TARGET_AND_DESTINATION" && (target != selectedTarget || target == null || destination == null || destination !in targets)) return
        val payload = mutableMapOf<String, Any>("piece_id" to piece, "ability_id" to ability, "borrowed" to selectedBorrowed)
        target?.let { payload["target"] = mapOf("row" to it.row, "column" to it.column) }
        destination?.let { payload["destination"] = mapOf("row" to it.row, "column" to it.column) }
        send("CastAbility", payload)
        clearSelection()
    }
    fun move(destination: OnlineSquare, promotion: String? = null): String? {
        if (destroyingSight || selectedItemSlot != null || selectedAbility != null) return null
        val piece = selectedPiece ?: return null
        val current = state ?: return null
        if (!connected || destination !in targets ||
            current.pieces.none { it.id == piece && it.side == current.viewerSide }) return null
        val payload = mutableMapOf<String, Any>("piece_id" to piece, "destination" to mapOf("row" to destination.row, "column" to destination.column))
        promotion?.let { payload["promotion"] = it }
        val request = UUID.randomUUID().toString()
        moveRequest = request; moveReceipt = null
        send("MovePiece", payload,request); clearSelection()
        return request
    }
    /** Проверки доступности — только UX; окончательное решение принимает сервер. */
    fun canOpenShop(pieceId: Int): Boolean {
        val current = state ?: return false
        val piece = current.pieces.firstOrNull { it.id == pieceId && it.side == current.viewerSide }
            ?: return false
        return connected && matchPhase == OnlineMatchPhase.MATCH && !current.outcome.finished &&
            current.items.catalog.isNotEmpty() && current.items.inventory(pieceId) != null &&
            (!current.items.heroShopOnly || piece.body == "KING" ||
                piece.heroId != null && piece.heroId != "ILLUSION" && !piece.isIllusion)
    }
    fun canBuyItem(pieceId: Int, itemId: String): Boolean {
        val current = state ?: return false
        if (!canOpenShop(pieceId) || buyPending || current.activeSide != current.viewerSide) return false
        if (current.items.purchaseUsed) return false
        val item = current.items.catalog.firstOrNull { it.itemId == itemId } ?: return false
        val inventory = current.items.inventory(pieceId) ?: return false
        if (inventory.slots.none { it == null }
            || itemId == "WITHERED_BRANCH" && current.items.branchStock <= 0
            || itemId == "POCKET_WARRIOR" && current.items.pocketWarriorStock <= 0
            || itemId == "PIRATES_SIGHT" && current.items.piratesSightStock <= 0) return false
        val halves = if (current.viewerSide == org.mobachess.match.state.OnlineSide.WHITE) current.economy.whiteHalves else current.economy.blackHalves
        return halves.toLong() >= item.price.toLong() * 2
    }
    fun buyItem(pieceId: Int, itemId: String): Boolean {
        if (!canBuyItem(pieceId, itemId)) return false
        val current = state ?: return false
        val request = UUID.randomUUID().toString()
        purchaseError = null
        pendingBuy = PendingCommand(request, current.matchId, current.version, "BuyItem")
        send("BuyItem", ItemCommands.buy(pieceId, itemId), request, current.version)
        return true
    }
    fun canUseItem(pieceId: Int, slot: Int): Boolean {
        val current = state ?: return false
        if (!connected || matchPhase != OnlineMatchPhase.MATCH || current.outcome.finished ||
            current.activeSide != current.viewerSide || current.items.itemUseUsed ||
            current.pieces.none { it.id == pieceId && it.side == current.viewerSide }) return false
        val item = current.items.inventory(pieceId)?.slots?.getOrNull(slot) ?: return false
        return item != "LOST_TELESCOPE" && current.items.catalog.any { it.itemId == item }
    }
    fun selectItem(slot: Int): Boolean {
        val piece = selectedPiece ?: return false
        if (!canUseItem(piece, slot)) return false
        val current = state ?: return false
        val item = current.items.inventory(piece)!!.slots[slot]
        selectedAbility = null; selectedBorrowed = false; selectedTarget = null
        destroyingSight = false
        selectedItemSlot = slot; targets = emptyList(); targetRequest = null
        if (current.items.catalog.first { it.itemId == item }.targeted) {
            targetRequest = UUID.randomUUID().toString()
            send("GetItemTargets", ItemCommands.query(piece, slot), targetRequest!!)
        } else useSelectedItem()
        return true
    }
    fun useSelectedItem(target: OnlineSquare? = null): Boolean {
        val piece = selectedPiece ?: return false
        val slot = selectedItemSlot ?: return false
        if (!canUseItem(piece, slot)) return false
        val current = state ?: return false
        val item = current.items.inventory(piece)!!.slots[slot]
        val targeted = current.items.catalog.first { it.itemId == item }.targeted
        if (targeted != (target != null) || target != null && target !in targets) return false
        send("UseItem", ItemCommands.use(piece, slot, target))
        clearSelection()
        return true
    }
    fun canSelectSightAttack(): Boolean {
        val current = state ?: return false
        return connected && matchPhase == OnlineMatchPhase.MATCH && !current.outcome.finished &&
            current.activeSide == current.viewerSide && !current.moveUsed &&
            current.pieces.any { it.id == selectedPiece && it.side == current.viewerSide } &&
            current.items.sights.any { it.owner != current.viewerSide }
    }
    fun selectSightAttack(): Boolean {
        if (!canSelectSightAttack()) return false
        val piece = selectedPiece ?: return false
        selectedAbility = null; selectedBorrowed = false; selectedTarget = null; selectedItemSlot = null
        destroyingSight = true; targets = emptyList()
        targetRequest = UUID.randomUUID().toString()
        send("GetSightTargets", mapOf("piece_id" to piece), targetRequest!!)
        return true
    }
    fun destroySight(target: OnlineSquare): Boolean {
        val piece = selectedPiece ?: return false
        if (!destroyingSight || !canSelectSightAttack() || target !in targets) return false
        send("DestroySight", ItemCommands.destroySight(piece, target))
        clearSelection()
        return true
    }
    fun sandboxPlace(entry: org.mobachess.match.state.SandboxCatalogEntry, side: org.mobachess.match.state.OnlineSide, square: OnlineSquare): Boolean {
        if (sandboxState?.catalog?.contains(entry) != true) return false
        val payload = mutableMapOf<String, Any>("body" to entry.body, "side" to side.name,
            "position" to mapOf("row" to square.row,"column" to square.column))
        entry.heroId?.let { payload["hero_id"] = it }
        return sandboxEdit("SandboxPlace", payload)
    }
    fun sandboxClear(): Boolean = sandboxEdit("SandboxClear")
    fun sandboxResetResources(): Boolean = sandboxEdit("SandboxResetResources")
    private fun sandboxEdit(type: String, payload: Map<String, Any> = emptyMap()): Boolean {
        val current = state ?: return false
        if (!sandbox || !connected || sandboxEditorPending) return false
        val request = UUID.randomUUID().toString()
        pendingSandboxEdit = PendingCommand(request, current.matchId, current.version, type)
        sandboxEditorStatus = when (type) {
            "SandboxClear" -> "Очистка доски. Ждём подтверждения…"
            "SandboxPlace" -> "Размещение фигуры. Ждём подтверждения…"
            else -> "Сброс ресурсов. Ждём подтверждения…"
        }
        status = sandboxEditorStatus!!
        send(type, payload, request, current.version)
        clearSelection()
        return true
    }
    private fun confirmSandboxEdit() {
        val pending = pendingSandboxEdit ?: return
        if (!pending.confirmed(state)) return
        pendingSandboxEdit = null
        sandboxEditorStatus = when (pending.type) {
            "SandboxClear" -> {
                visuals.reset(); movements.reset(); boardSounds.reset(); bountyCoins.reset(); goldIncome.reset(); sightPulses.reset(); rootConsumption.reset()
                "Доска очищена. Остались два короля."
            }
            "SandboxPlace" -> "Фигура размещена."
            else -> "Ресурсы восстановлены."
        }
    }
    private fun sandboxEditFailure(type: String) = when (type) {
        "SandboxClear" -> "Очистка отклонена"
        "SandboxPlace" -> "Размещение отклонено"
        else -> "Сброс ресурсов отклонён"
    }
    private fun interruptSandboxEdit() {
        if (pendingSandboxEdit == null) return
        pendingSandboxEdit = null
        sandboxEditorStatus = "Соединение прервано. Проверьте доску после восстановления."
    }
    fun canEndTurn(): Boolean {
        val current = state ?: return false
        return connected && !sandboxEditorPending && matchPhase == OnlineMatchPhase.MATCH && !current.outcome.finished &&
            current.activeSide == current.viewerSide && (sandbox || current.moveUsed)
    }
    fun endTurn() { if (canEndTurn()) { send("EndTurn"); clearSelection() } }
    fun resign(): Boolean {
        if (!connected || draftCancellation != null) return false
        if (matchPhase == OnlineMatchPhase.DRAFT) {
            val draft = draftState ?: return false
            if (draftResignPending) return false
            val request = UUID.randomUUID().toString()
            draftError = null; draftResignPending = true; draftResignRequest = request
            send("Resign", requestId = request, expectedVersion = draft.version)
            return true
        }
        if (state == null || state!!.outcome.finished) return false
        send("Resign"); return true
    }
    fun leaveQueue() { if (connected && matchId == null) send("QueueLeave") }
    fun clearSelection() { destroyingSight = false; selectedItemSlot = null; selectedAbility = null; selectedBorrowed = false; selectedTarget = null; selectedPiece = null; targets = emptyList(); targetRequest = null }
    private fun send(type: String, payload: Map<String, Any> = emptyMap(), requestId: String = UUID.randomUUID().toString(), expectedVersion: Long? = state?.version ?: draftState?.version) {
        if (sandbox && !sandboxEditorPending) sandboxEditorStatus = null
        transport?.send(GameProtocol.encode(type, requestId, matchId, expectedVersion, payload))
    }
    override fun close() {
        boardSounds.reset()
        val finalMessage = if (!sandbox && connected && matchId == null) GameProtocol.encode("QueueLeave") else null
        disposed = true; connectionPhase = OnlineConnectionPhase.CLOSED; generation++; pendingBuy = null; purchaseError = null; pendingSandboxEdit = null; retryTask?.close(); retryTask = null
        (retryScheduler as? AutoCloseable)?.close(); transport?.close(finalMessage)
    }
}

