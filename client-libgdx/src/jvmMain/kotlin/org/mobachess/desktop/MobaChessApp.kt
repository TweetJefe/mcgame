package org.mobachess.desktop

import com.badlogic.gdx.Game
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Screen
import com.badlogic.gdx.Preferences
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import org.mobachess.assets.GameAssets
import org.mobachess.audio.BackgroundMusic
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
import org.mobachess.session.LocalSandboxSession
import org.mobachess.settings.ClientSettings

/** Приложение владеет общими настройками, музыкой и ресурсами независимо от экранов. */
class MobaChessApp(private val settingsStorage: Preferences? = null) : Game(), ScreenNavigation {
    private lateinit var assets: GameAssets
    private lateinit var settings: ClientSettings
    private lateinit var music: BackgroundMusic
    private lateinit var brightness: BrightnessRenderer
    private val catalog = HeroCatalog()
    private val flow = if (System.getProperty("mobachess.flowSmoke") == "true") UiFlowSmoke(this) else null
    private var frames = 0
    private var captured = false

    override fun create() {
        settings = ClientSettings(settingsStorage ?: Gdx.app.getPreferences("mobachess-client"))
        music = BackgroundMusic(settings).also { it.start() }
        brightness = BrightnessRenderer(settings)
        when {
            System.getProperty("mobachess.smoke") == "true" -> {
                assets = GameAssets()
                setScreen(MatchScreen())
            }
            System.getProperty("mobachess.sandboxSmoke") == "true" -> {
                assets = GameAssets()
                setScreen(MatchScreen(LocalSandboxSession(), assets, false, this))
            }
            else -> setScreen(LoadingScreen { ready -> assets = ready; menu() })
        }
    }

    private fun navigate(factory: () -> Screen) {
        Gdx.app.postRunnable {
            val previous = screen
            setScreen(factory())
            previous?.dispose()
        }
    }
    override fun menu() = navigate { MainMenuScreen(assets, this, catalog) }
    override fun heroes() = navigate { HeroesScreen(assets, this, catalog) }
    override fun settings() = navigate { SettingsScreen(assets, this, settings) }
    override fun sandbox() = navigate { MatchScreen(LocalSandboxSession(), assets, false, this) }
    override fun localMatch() = navigate {
        val session = flow?.let { LocalDraftSession(it.clock) } ?: LocalDraftSession()
        DraftScreen(assets, this, catalog, session)
    }
    override fun match(session: GameSession) = navigate { MatchScreen(session, assets, false, this) }

    override fun render() {
        music.update()
        super.render()
        brightness.draw()
        if (screen !is LoadingScreen) flow?.update(screen)
        frames++
        val path = System.getProperty("mobachess.capture")
        if (flow == null && screen !is MatchScreen && screen !is LoadingScreen && path != null && !captured && frames >= 20 &&
            Gdx.graphics.backBufferWidth > 0 && Gdx.graphics.backBufferHeight > 0) {
            val image = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
            PixmapIO.writePNG(Gdx.files.absolute(path), image, 6, true); image.dispose(); captured = true
        }
    }

    override fun pause() { super.pause(); music.pause() }
    override fun resume() { super.resume(); music.resume() }
    override fun dispose() {
        screen?.dispose()
        if (::assets.isInitialized) assets.dispose()
        music.dispose(); brightness.dispose()
    }
}
