package org.mobachess.screen

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.InputMultiplexer
import com.badlogic.gdx.ScreenAdapter
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.viewport.FitViewport
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets
import org.mobachess.session.GameSession
import org.mobachess.screen.menu.ControlAppearance
import org.mobachess.screen.menu.bindCommand
import org.mobachess.screen.menu.bindSelection
import org.mobachess.screen.menu.MenuDecoration
import org.mobachess.screen.menu.installControlKeyboard

interface ScreenNavigation {
    fun menu()
    fun heroes()
    fun localMatch()
    fun settings() {}
    fun serverAddress() {}
    fun sandbox()
    fun match(session: GameSession)
    val onlineConfigured: Boolean get() = false
    val accountName: String? get() = null
    val restoringAccount: Boolean get() = false
    val accountNotice: String? get() = null
    fun play() = localMatch()
    fun account() {}
    fun sessions() {}
    fun friends() {}
    fun invitedMatch(inviteId: String) {}
    fun history() {}
    fun historyFromProfile() = history()
    fun logout() {}
    fun pendingResult(matchId: String?) {}
    fun onlineDraft(session: org.mobachess.session.online.OnlineGameSession) { session.close(); menu() }
    fun onlineMatch(session: org.mobachess.session.online.OnlineGameSession) { session.close(); menu() }
}

/** Общая простая оболочка экранов, без правил матча и драфта. */
abstract class SimpleScreen(protected val assets: GameAssets, protected val navigation: ScreenNavigation) : ScreenAdapter() {
    val viewport = FitViewport(1600f, 900f)
    val stage = Stage(viewport)
    protected val batch = SpriteBatch()
    protected val skin = Skin()
    protected val root = Table()
    protected val gold = Color.valueOf("E5C88B")
    protected val muted = Color.valueOf("C2AEA6")
    protected val controlAppearance = ControlAppearance(assets.pixel)

    init {
        skin.add("default", Label.LabelStyle(assets.font, Color.valueOf("EEE9DF")))
        skin.add("small", Label.LabelStyle(assets.small, Color.valueOf("EEE9DF")))
        skin.add("default", controlAppearance.textButtonStyle(assets.font))
        skin.add("primary", controlAppearance.textButtonStyle(assets.font, ControlAppearance.Emphasis.PRIMARY))
        skin.add("danger", controlAppearance.textButtonStyle(assets.font, ControlAppearance.Emphasis.DANGER))
        skin.add("card", controlAppearance.cardStyle())
        skin.add("default", controlAppearance.windowStyle(assets.font))
        installControlKeyboard(stage)
        root.setFillParent(true)
        root.pad(40f)
        stage.addActor(root)
    }

    protected fun background(hex: String) = TextureRegionDrawable(TextureRegion(assets.pixel)).tint(Color.valueOf(hex))
    protected fun installTextFieldStyle() {
        skin.add("default", controlAppearance.fieldStyle(assets.font, assets.small))
    }

    protected fun label(text: String, small: Boolean = false): Label = Label(text, skin, if (small) "small" else "default")
    protected fun button(text: String, name: String = text, action: () -> Unit): TextButton = TextButton(text, skin).apply {
        this.name = name
        label.setUiFontScale(.84f)
    }.bindCommand(action)

    protected fun selectionButton(text: String, name: String, action: () -> Unit): TextButton = TextButton(text, skin).apply {
        this.name = name
        label.setUiFontScale(.84f)
    }.bindSelection(action)

    protected open fun update(delta: Float) {}
    protected open fun back() { navigation.menu() }
    override fun show() {
        Gdx.input.inputProcessor = InputMultiplexer(stage, object : InputAdapter() {
            override fun keyDown(keycode: Int): Boolean {
                if (keycode != Input.Keys.ESCAPE) return false
                back(); return true
            }
        })
    }
    override fun render(delta: Float) {
        update(delta)
        viewport.apply()
        Gdx.gl.glClearColor(.025f, .035f, .045f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        batch.projectionMatrix = viewport.camera.combined
        batch.begin()
        batch.color = Color.WHITE
        drawBackground()
        batch.color = Color.WHITE
        batch.end()
        stage.act(delta.coerceAtMost(.1f)); stage.draw()
    }
    protected open fun drawBackground() {
        batch.draw(assets.texture(assets.backgroundPath), 0f, 0f, 1600f, 900f)
        for (i in 0 until 40) {
            val t = (i + .5f) / 40f
            batch.setColor(MenuDecoration.INK.r, MenuDecoration.INK.g, MenuDecoration.INK.b,
                .86f - .16f * kotlin.math.sin(Math.PI * t).toFloat())
            batch.draw(assets.pixel, i * 40f, 0f, 40f, 900f)
        }
    }
    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun hide() { Gdx.input.inputProcessor = null }
    override fun dispose() { stage.dispose(); skin.dispose(); batch.dispose() }
}
