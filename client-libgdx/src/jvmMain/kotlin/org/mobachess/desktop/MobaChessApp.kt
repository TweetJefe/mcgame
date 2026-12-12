package org.mobachess.desktop

import com.badlogic.gdx.Game
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Screen
import com.badlogic.gdx.Preferences
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import org.mobachess.assets.GameAssets
import org.mobachess.audio.BackgroundMusic
import org.mobachess.audio.BoardSound
import org.mobachess.audio.BoardSoundPlayer
import org.mobachess.presentation.HeroCatalog
import org.mobachess.render.BrightnessRenderer
import org.mobachess.screen.DraftScreen
import org.mobachess.screen.HeroesScreen
import org.mobachess.screen.LoadingScreen
import org.mobachess.screen.MainMenuScreen
import org.mobachess.screen.MatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.screen.SettingsScreen
import org.mobachess.session.GameSession
import org.mobachess.session.LocalDraftSession
import org.mobachess.settings.ClientSettings
import org.mobachess.settings.ClientLaunchConfig
import org.mobachess.settings.ServerAddressSettings
import org.mobachess.screen.ServerAddressScreen
import org.mobachess.session.account.AccountSession
import org.mobachess.session.account.PresenceHeartbeat
import org.mobachess.screen.FriendsFeed
import org.mobachess.screen.FriendsScreen
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.session.online.MatchSearchController
import org.mobachess.session.online.OnlineMatchPhase
import org.mobachess.auth.AccountScreen
import org.mobachess.auth.AuthEntry
import org.mobachess.auth.StartupAuthScreen
import org.mobachess.screen.AccountSessionsScreen
import org.mobachess.screen.AccountHistoryScreen
import org.mobachess.screen.OnlineDraftScreen
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.transport.platform.PlatformAccountApi

/** Приложение владеет общими настройками, музыкой и ресурсами независимо от экранов. */
class MobaChessApp(
    private val settingsStorage: Preferences? = null,
    matchSearchOverride: MatchSearchController? = null,
    private val launchConfig: ClientLaunchConfig = ClientLaunchConfig.load(),
) : Game(), ScreenNavigation {
    private lateinit var assets: GameAssets
    private lateinit var settings: ClientSettings
    private lateinit var music: BackgroundMusic
    private lateinit var turnSounds: BoardSoundPlayer
    private lateinit var brightness: BrightnessRenderer
    private val catalog = HeroCatalog()
    private val flow = if (System.getProperty("mobachess.flowSmoke") == "true") UiFlowSmoke(this) else null
    private var frames = 0
    private var captured = false
    private var accountUiPrepared = false
    private val initialBackendUrl = launchConfig.initialBackendUrl
    private var backendUrl: String? = initialBackendUrl
    private lateinit var serverAddresses: ServerAddressSettings
    private var accountSession: AccountSession? = null
    private var presence: PresenceHeartbeat? = null
    private var friendsFeed: FriendsFeed? = null
    private var backendError: String? = null
    private var authEntry = AuthEntry.REGISTER
    private var pendingResultMatchId: String? = null
    private var onlineUiFlow: OnlineUiFlowSmoke? = null
    private var navigationVersion = 0L
    private val matchSearch = matchSearchOverride ?: MatchSearchController(createSession = {
        val account = requireNotNull(accountSession)
        OnlineGameSession(dispatch = { action -> Gdx.app.postRunnable(action) }, ticketSupplier = account::ticket).withTurnSound()
    })
    override val onlineConfigured: Boolean get() = launchConfig.playtest || backendUrl != null
    override val accountName: String? get() = accountSession?.identity?.username
    override var restoringAccount = false
        private set
    override val accountNotice: String? get() = accountSession?.state?.storageWarning ?: accountSession?.error

    private fun playTurnSound() = turnSounds.play(BoardSound.YOUR_TURN)

    private fun OnlineGameSession.withTurnSound() = apply { onYourTurn = ::playTurnSound }

    private fun directMatch(serverUrl: String): OnlineMatchScreen {
        val session = OnlineGameSession(serverUrl, System.getProperty("mobachess.ticket", "alice-local"),
            dispatch = { Gdx.app.postRunnable(it) }).withTurnSound()
        return OnlineMatchScreen(assets, this, session, settings).also { session.connect() }
    }

    override fun create() {
        val preferences = settingsStorage ?: Gdx.app.getPreferences("mobachess-client")
        settings = ClientSettings(preferences)
        turnSounds = BoardSoundPlayer(settings)
        serverAddresses = ServerAddressSettings(preferences)
        music = BackgroundMusic(settings).also { it.start() }
        brightness = BrightnessRenderer(settings)
        initialBackendUrl?.let(::configureBackend)
        when {
            System.getProperty("mobachess.onlineUiFlowSmoke") == "true" -> {
                assets = GameAssets()
                val account = requireNotNull(accountSession) { "Online UI flow requires backendUrl" }
                setScreen(accountScreen(account))
                onlineUiFlow = OnlineUiFlowSmoke(this, account).also { it.start() }
            }
            System.getProperty("mobachess.accountUiSmoke") == "true" -> {
                assets = GameAssets()
                account()
            }
            (System.getProperty("mobachess.ebisuUiSmoke") == "true" || (System.getProperty("mobachess.threeHeroesUiSmoke") == "true" || System.getProperty("mobachess.nextThreeHeroesUiSmoke") == "true" || System.getProperty("mobachess.terrainTrioUiSmoke") == "true" || System.getProperty("mobachess.lifeTrioUiSmoke") == "true" || System.getProperty("mobachess.finalFiveUiSmoke") == "true")) -> {
                println("ONLINE_HEROES_UI_SMOKE_START")
                assets = GameAssets()
                setScreen(directMatch(System.getProperty("mobachess.serverUrl")))
            }
            System.getProperty("mobachess.smoke") == "true" -> {
                assets = GameAssets()
                setScreen(MatchScreen(settings = settings))
            }
            System.getProperty("mobachess.sandboxSmoke") == "true" -> {
                assets = GameAssets()
                sandbox()
            }
            else -> {
                setScreen(LoadingScreen { ready ->
                    assets = ready
                    val serverUrl = System.getProperty("mobachess.serverUrl")
                    if (serverUrl.isNullOrBlank()) {
                        if (launchConfig.playtest) showAuthentication(AuthEntry.LOGIN)
                        else serverAddress()
                    }
                    else navigate { directMatch(serverUrl) }
                })
            }
        }
    }

    private fun navigate(factory: () -> Screen) {
        val requestedVersion = ++navigationVersion
        Gdx.app.postRunnable {
            if (requestedVersion != navigationVersion) return@postRunnable
            val previous = screen
            setScreen(factory())
            previous?.dispose()
        }
    }
    private fun closeBackend() {
        matchSearch.close()
        friendsFeed?.close()
        presence?.close()
        accountSession?.close()
        friendsFeed = null
        presence = null
        accountSession = null
        backendUrl = null
        backendError = null
        pendingResultMatchId = null
        authEntry = AuthEntry.REGISTER
    }

    private fun configureBackend(address: String) {
        closeBackend()
        backendUrl = address
        try {
            val accountSmoke = System.getProperty("mobachess.accountUiSmoke") == "true" ||
                System.getProperty("mobachess.onlineUiFlowSmoke") == "true"
            val account = if (accountSmoke) AccountSession(PlatformAccountApi(address)) else AccountSession(address)
            accountSession = account
            presence = PresenceHeartbeat(account)
            friendsFeed = FriendsFeed(account)
        } catch (_: Exception) {
            closeBackend()
            backendError = "Не удалось настроить подключение. Проверьте адрес сервера."
        }
    }

    override fun serverAddress() {
        if (launchConfig.playtest) return
        navigate { addressScreen() }
    }

    private fun addressScreen() = ServerAddressScreen(assets, this, backendUrl ?: serverAddresses.address,
            connect = { selected ->
                serverAddresses.remember(selected)
                configureBackend(selected)
                val account = accountSession
                if (account == null) showBackendError()
                else navigate { StartupAuthScreen(assets, this, account, ::showAuthentication) }
            },
            offline = { closeBackend(); menu() })

    private fun showAuthentication(entry: AuthEntry) {
        authEntry = entry
        menu()
    }

    private fun accountScreen(
        account: AccountSession,
        playAfterLogin: Boolean = false,
        initialRegistration: Boolean = false,
        requiredSignIn: Boolean = false,
    ) = AccountScreen(
        assets, this, account, playAfterLogin, initialRegistration, requiredSignIn,
        playtestMode = launchConfig.playtest, telegramBotUrl = launchConfig.telegramBotUrl,
    )

    override fun menu() = navigate {
        val account = accountSession
        when {
            onlineConfigured && account == null -> backendErrorScreen()
            onlineConfigured && (account?.identity == null || account.pendingRecoveryKey != null) ->
                accountScreen(requireNotNull(account),
                    initialRegistration = authEntry == AuthEntry.REGISTER, requiredSignIn = true)
            else -> MainMenuScreen(assets, this, catalog, friendsFeed, matchSearch)
        }
    }
    override fun play() {
        if (!onlineConfigured) { localMatch(); return }
        val account = accountSession
        if (account == null) { showBackendError(); return }
        if (account.identity == null) navigate { accountScreen(account, playAfterLogin = true) }
        else {
            matchSearch.start()
            if (screen !is MainMenuScreen) menu()
        }
    }
    override fun account() {
        val account = accountSession
        if (account == null) { showBackendError(); return }
        navigate { accountScreen(account) }
    }
    override fun history() = showHistory(fromProfile = false)
    override fun historyFromProfile() = showHistory(fromProfile = true)

    private fun showHistory(fromProfile: Boolean) {
        val account = accountSession
        if (account == null) { showBackendError(); return }
        navigate { if (account.identity == null) accountScreen(account) else AccountHistoryScreen(assets, this, account, pendingResultMatchId, fromProfile) }
    }
    override fun sessions() {
        val account = accountSession
        if (account == null) { showBackendError(); return }
        navigate {
            if (account.identity == null) accountScreen(account)
            else AccountSessionsScreen(assets, this, account)
        }
    }
    override fun logout() {
        matchSearch.close()
        pendingResultMatchId = null
        authEntry = AuthEntry.LOGIN
        accountSession?.logout()
        menu()
    }
    override fun friends() {
        val account = accountSession ?: return showBackendError()
        val feed = friendsFeed ?: return showBackendError()
        val fromProfile = screen is AccountScreen
        navigate {
            if (account.identity == null) accountScreen(account)
            else FriendsScreen(assets, this, account, feed, fromProfile)
        }
    }

    override fun invitedMatch(inviteId: String) {
        if (!matchSearch.cancel()) return
        val account = accountSession ?: return showBackendError()
        val owner = account.identity?.sessionId
        val invite = friendsFeed?.snapshot?.matchInvites?.firstOrNull { it.id == inviteId }
        navigate {
            if (owner == null || account.identity?.sessionId != owner) accountScreen(account)
            else OnlineDraftScreen(assets, this, OnlineGameSession(
                dispatch = { action -> Gdx.app.postRunnable(action) },
                ticketSupplier = { account.inviteTicket(inviteId) },
                resumeTicketSupplier = account::ticket,
                onMatchFound = { account.cancelInvite(inviteId); Unit }
            ).withTurnSound(), invitation = invite)
        }
    }
    override fun pendingResult(matchId: String?) { pendingResultMatchId = matchId }
    override fun onlineDraft(session: OnlineGameSession) = navigate {
        OnlineDraftScreen(assets, this, session, connect = !session.connected && session.draftState == null && session.state == null)
    }
    override fun onlineMatch(session: OnlineGameSession) = navigate { OnlineMatchScreen(assets, this, session, settings) }
    private fun showBackendError() = navigate { backendErrorScreen() }
    private fun backendErrorScreen(): Screen =
        object : org.mobachess.screen.SimpleScreen(assets, this) {
            init {
                if (launchConfig.playtest) {
                    root.add(label("Не удалось открыть плейтест. Попробуйте ещё раз.", true)).padBottom(24f).row()
                    root.add(button("Повторить", "playtest-retry") {
                        configureBackend(requireNotNull(initialBackendUrl))
                        showAuthentication(AuthEntry.LOGIN)
                    }).width(300f).height(48f).row()
                } else {
                    root.add(label(backendError ?: "Адрес платформы не настроен", true)).padBottom(24f).row()
                    root.add(button("Изменить сервер", "server-change", this@MobaChessApp::serverAddress)).width(300f).height(48f).row()
                }
                root.add(button("Выйти из игры", "back") { Gdx.app.exit() }).width(300f).height(48f)
            }
        }
    override fun heroes() = navigate { HeroesScreen(assets, this, catalog) }
    override fun settings() = navigate { SettingsScreen(assets, this, settings, playtestMode = launchConfig.playtest) }
    override fun sandbox() {
        if (!matchSearch.cancel()) return
        navigate {
            if (onlineConfigured) {
                val account = accountSession
                when {
                    account == null -> backendErrorScreen()
                    account.identity == null || account.pendingRecoveryKey != null ->
                        accountScreen(account, requiredSignIn = true)
                    else -> {
                        val session = OnlineGameSession(
                            dispatch = { action -> Gdx.app.postRunnable(action) },
                            ticketSupplier = account::sandboxTicket, sandbox = true)
                        OnlineMatchScreen(assets, this, session, settings).also { session.connect() }
                    }
                }
            } else {
                // Только отдельный локальный/диагностический запуск без выбранного backend.
                val configured = System.getProperty("mobachess.sandboxUrl")?.takeIf { it.isNotBlank() }
                    ?: System.getProperty("mobachess.serverUrl")?.takeIf { it.isNotBlank() }
                    ?: "wss://localhost:8765/ws"
                val endpoint = java.net.URI(configured).resolve("/ws/sandbox").toString()
                val session = OnlineGameSession(endpoint, System.getProperty("mobachess.ticket", "alice-local"),
                    dispatch = { action -> Gdx.app.postRunnable(action) }, sandbox = true)
                OnlineMatchScreen(assets, this, session, settings).also { session.connect() }
            }
        }
    }
    override fun localMatch() {
        if (!matchSearch.cancel()) return
        navigate {
            val session = flow?.let { LocalDraftSession(it.clock) } ?: LocalDraftSession()
            DraftScreen(assets, this, catalog, session, ::playTurnSound)
        }
    }
    override fun match(session: GameSession) = navigate { MatchScreen(session, assets, false, this, settings) }

    override fun render() {
        music.update()
        presence?.update()
        matchSearch.takeFoundSession()?.let { session ->
            // Назначенный матч имеет приоритет над ещё не выполненными переходами из меню.
            navigationVersion++
            val previous = screen
            setScreen(if (session.matchPhase == OnlineMatchPhase.MATCH)
                OnlineMatchScreen(assets, this, session, settings)
            else OnlineDraftScreen(assets, this, session, connect = false))
            previous?.dispose()
        }
        if (System.getProperty("mobachess.accountUiSmoke") == "true" && !accountUiPrepared && screen is AccountScreen) {
            val accountScreen = screen as AccountScreen
            val playtest = accountScreen.stage.root.findActor<com.badlogic.gdx.scenes.scene2d.ui.TextField>("account-playtest-key")
            val password = accountScreen.stage.root.findActor<com.badlogic.gdx.scenes.scene2d.ui.TextField>("account-password")
            if (playtest != null) {
                check(playtest.isPasswordMode) { "Playtest key field must be masked" }
                playtest.text = "CG" + "A".repeat(32)
            } else {
                check(requireNotNull(password).isPasswordMode) { "Account password field must be masked" }
                password.text = "masked-ui-sample"
                accountScreen.stage.root.findActor<com.badlogic.gdx.scenes.scene2d.ui.TextField>("account-username").text = "Player"
            }
            accountUiPrepared = true
        }
        super.render()
        brightness.draw()
        onlineUiFlow?.update(screen)
        if (screen !is LoadingScreen) flow?.update(screen)
        frames++
        val path = System.getProperty("mobachess.capture")
        val allowAccountCapture = screen !is AccountScreen || System.getProperty("mobachess.accountUiSmoke") == "true"
        if (allowAccountCapture && flow == null && screen !is MatchScreen && screen !is LoadingScreen && path != null && !captured && frames >= 20 &&
            Gdx.graphics.backBufferWidth > 0 && Gdx.graphics.backBufferHeight > 0) {
            val image = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
            PixmapIO.writePNG(Gdx.files.absolute(path), image, 6, true); image.dispose(); captured = true
            if (System.getProperty("mobachess.accountUiSmoke") == "true") {
                check(accountUiPrepared) { "Account screen was not rendered" }
                println("ACCOUNT_UI_SMOKE_PASSED: masked password form rendered"); Gdx.app.exit()
            }
        }
    }

    override fun pause() { super.pause(); music.pause(); presence?.pause() }
    override fun resume() { super.resume(); music.resume(); presence?.resume() }
    override fun dispose() {
        matchSearch.close()
        screen?.dispose()
        onlineUiFlow?.close()
        if (::assets.isInitialized) assets.dispose()
        friendsFeed?.close()
        presence?.close()
        accountSession?.close()
        turnSounds.dispose()
        music.dispose(); brightness.dispose()
    }
}
