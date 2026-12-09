package org.mobachess

import com.badlogic.gdx.*
import com.badlogic.gdx.backends.lwjgl3.*
import com.badlogic.gdx.graphics.*
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.HeroCatalog
import org.mobachess.screen.MainMenuScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession

/** Снимки настоящей Scene2D-сцены и проверка маршрутов без сети и запуска партии. */
object BrandMenuUiSmoke {
    private class Navigation(override val onlineConfigured: Boolean=false): ScreenNavigation {
        override var accountName: String?=null
        override var restoringAccount=false
        override var accountNotice: String?=null
        val calls=mutableListOf<String>()
        override fun menu() { calls.add("menu") }
        override fun heroes() { calls.add("heroes") }
        override fun sandbox() { calls.add("sandbox") }
        override fun localMatch() { calls.add("local") }
        override fun match(session: GameSession) {}
        override fun play() { calls.add("play") }
        override fun settings() { calls.add("settings") }
        override fun account() { calls.add("account") }
        override fun friends() { calls.add("friends") }
        override fun history() { calls.add("history") }
    }
    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable?=null
        Lwjgl3Application(object: ApplicationAdapter() {
            lateinit var assets: GameAssets
            override fun create() { assets=GameAssets() }
            override fun render() {
                try { verify() } catch(error: Throwable) { failure=error }
                finally { Gdx.app.exit() }
            }
            private fun verify() {
                val nav=Navigation()
                val screen=MainMenuScreen(assets,nav,HeroCatalog())
                try {
                    screen.resize(1600,900); screen.show(); screen.render(.1f)
                    capture(screen,"local",1600,900)
                    for(id in listOf("play","heroes","sandbox","settings")) click(screen,id)
                    assertEquals(listOf("play","heroes","sandbox","settings"),nav.calls)
                    val heroes=screen.stage.root.findActor<Actor>("heroes")
                    move(screen,heroes); capture(screen,"hover-heroes",1600,900)
                    val p=screen.viewport.project(heroes.localToStageCoordinates(Vector2(heroes.width/2,heroes.height/2)))
                    Gdx.input.inputProcessor.touchDown(p.x.toInt(),899-p.y.toInt(),0,Input.Buttons.LEFT)
                    capture(screen,"pressed-heroes",1600,900)
                    Gdx.input.inputProcessor.touchUp(p.x.toInt(),899-p.y.toInt(),0,Input.Buttons.LEFT)
                    click(screen,"local-play"); assertEquals("local",nav.calls.last())
                    click(screen,"about")
                    assertNotNull(screen.stage.root.findActor<Actor>("menu-about"))
                    repeat(5) { screen.render(.1f) }
                    capture(screen,"about",1600,900)
                    click(screen,"about-close")
                    repeat(10) { screen.render(.1f) }
                    screen.stage.keyboardFocus=screen.stage.root.findActor("play")
                    Gdx.input.inputProcessor.keyDown(Input.Keys.DOWN)
                    assertEquals("heroes",screen.stage.keyboardFocus.name)
                    Gdx.input.inputProcessor.keyDown(Input.Keys.ENTER)
                    assertEquals("heroes",nav.calls.last())
                    capture(screen,"compact",1280,720)
                    capture(screen,"tall",1200,900)
                    capture(screen,"wide",1920,900)
                } finally { screen.dispose() }
                val online=Navigation(true)
                val signed=MainMenuScreen(assets,online,HeroCatalog())
                try {
                    signed.resize(1600,900); signed.show(); signed.render(.1f)
                    assertTrue(signed.stage.root.findActor<TextButton>("friends").isDisabled)
                    click(signed,"account"); assertEquals("account",online.calls.last())
                    online.restoringAccount=true; signed.render(.1f)
                    val before=online.calls.size
                    click(signed,"play"); click(signed,"account"); click(signed,"history")
                    assertEquals(before,online.calls.size)
                    capture(signed,"restoring",1600,900)
                    online.restoringAccount=false; online.accountName="Игрок с длинным именем"; signed.render(.1f)
                    click(signed,"friends"); click(signed,"history")
                    assertEquals(listOf("friends","history"),online.calls.takeLast(2))
                    val title=signed.stage.root.findActor<Actor>("menu-card-title")
                    assertTrue("Long account name overflow",title.width <= 342f)
                    capture(signed,"online",1600,900)
                } finally { signed.dispose() }
            }
            private fun move(screen: MainMenuScreen, actor: Actor) {
                val p=screen.viewport.project(actor.localToStageCoordinates(Vector2(actor.width/2,actor.height/2)))
                Gdx.input.inputProcessor.mouseMoved(p.x.toInt(),899-p.y.toInt())
                screen.render(.1f)
            }
            private fun click(screen: MainMenuScreen, id: String) {
                val actor=screen.stage.root.findActor<Actor>(id) ?: error("Missing $id")
                val p=screen.viewport.project(actor.localToStageCoordinates(Vector2(actor.width/2,actor.height/2)))
                Gdx.input.inputProcessor.touchDown(p.x.toInt(),899-p.y.toInt(),0,Input.Buttons.LEFT)
                Gdx.input.inputProcessor.touchUp(p.x.toInt(),899-p.y.toInt(),0,Input.Buttons.LEFT)
                screen.render(.1f)
            }
            private fun capture(screen: MainMenuScreen, name: String, width: Int, height: Int) {
                val buffer=FrameBuffer(Pixmap.Format.RGBA8888,width,height,false)
                try {
                    buffer.begin(); screen.resize(width,height); screen.render(.05f)
                    val image=Pixmap.createFromFrameBuffer(0,0,width,height)
                    try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/brand-menu/$name.png"),image,6,true) }
                    finally { image.dispose(); buffer.end() }
                } finally { buffer.dispose() }
                screen.resize(1600,900)
            }
            override fun dispose() { assets.dispose() }
        },Lwjgl3ApplicationConfiguration().apply {
            setTitle("Cursed Grid menu smoke"); setWindowedMode(1600,900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("BRAND_MENU_UI_OK: navigation, hover, press, keyboard, login state and four aspect ratios")
    }
}
