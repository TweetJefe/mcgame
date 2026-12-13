package org.mobachess.desktop

import org.mobachess.ClientBrand
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import org.lwjgl.system.Platform
import org.mobachess.settings.ClientLaunchConfig

fun main() {
    if (System.getProperty("mobachess.packagedRuntimeSmoke") == "true") {
        PackagedRuntimeSmoke.run()
        return
    }
    val launchConfig = ClientLaunchConfig.load()
    val config=Lwjgl3ApplicationConfiguration().apply {
        setTitle(if (launchConfig.playtest) "${ClientBrand.NAME} — Closed Playtest" else ClientBrand.NAME)
        // В macOS значок Dock задаёт пакет .app, GLFW не поддерживает значки отдельных окон.
        if (Platform.get() != Platform.MACOSX) {
            setWindowIcon(*ClientBrand.windowIcons.toTypedArray())
        }
        setWindowedMode(1440,810)
        setWindowSizeLimits(960,540,-1,-1)
        useVsync(true)
        setForegroundFPS(60)
        if (System.getProperty("mobachess.accountUiSmoke") == "true" || System.getProperty("mobachess.onlineUiFlowSmoke") == "true") {
            setInitialVisible(false)
            setPauseWhenMinimized(false)
            setPauseWhenLostFocus(false)
        }
        if ((System.getProperty("mobachess.threeHeroesUiSmoke") == "true" || System.getProperty("mobachess.nextThreeHeroesUiSmoke") == "true" || System.getProperty("mobachess.terrainTrioUiSmoke") == "true" || System.getProperty("mobachess.lifeTrioUiSmoke") == "true" || System.getProperty("mobachess.finalFiveUiSmoke") == "true")) {
            setPauseWhenMinimized(false)
            setPauseWhenLostFocus(false)
        }
    }
    Lwjgl3Application(MobaChessApp(launchConfig = launchConfig),config)
}
