package org.mobachess.desktop

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration

fun main() {
    if (System.getProperty("mobachess.packagedRuntimeSmoke") == "true") {
        PackagedRuntimeSmoke.run()
        return
    }
    val config=Lwjgl3ApplicationConfiguration().apply {
        setTitle("Moba Chess")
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
    Lwjgl3Application(MobaChessApp(),config)
}
