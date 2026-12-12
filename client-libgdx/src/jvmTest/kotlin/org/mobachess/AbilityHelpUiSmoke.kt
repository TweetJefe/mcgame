package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.graphics.glutils.HdpiMode
import com.badlogic.gdx.graphics.glutils.HdpiUtils
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonWriter
import com.badlogic.gdx.utils.viewport.FitViewport
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.mobachess.assets.GameAssets
import org.mobachess.assets.UiFonts
import org.mobachess.presentation.help.HelpContext
import org.mobachess.presentation.help.HeroAbilityHelp
import org.mobachess.render.BoardGeometry
import org.mobachess.screen.AbilityHelpTooltip
import org.mobachess.screen.MatchScreen
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.LocalGameSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.OnlineGameTransport

/** Реальный mouseMoved, Timer и Stage.act; без fire(enter) и без сетевого сервера. */
class AbilityHelpUiSmoke {
    private data class Step(val delay: Float, val action: () -> Unit)

    @Test fun tooltipsHoverFitAndDoNotChangeGameInputOrLeakOldContent() {
        assumeTrue(System.getProperty("mobachess.abilityHelpUiSmoke") == "true")
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            private lateinit var online: OnlineMatchScreen
            private lateinit var session: OnlineGameSession
            private var onlineDisposed = false
            private var local: MatchScreen? = null
            private var edgeStage: Stage? = null
            private var edgeSkin: Skin? = null
            private var edgeHelp: AbilityHelpTooltip? = null
            private lateinit var stage: Stage
            private var renderFrame: (Float) -> Unit = {}
            private val steps = ArrayDeque<Step>()
            private var deadline = 0L
            private var started = 0L
            private val sent = mutableListOf<String>()
            private val navigation = object : ScreenNavigation {
                override fun menu() {}
                override fun heroes() {}
                override fun localMatch() {}
                override fun sandbox() {}
                override fun match(session: GameSession) {}
            }
            override fun create() {
                try {
                    started = System.nanoTime()
                    assets = GameAssets()
                    prepare()
                } catch (error: Throwable) { failure = error; Gdx.app.exit() }
            }
            override fun render() {
                if (failure != null) return
                try {
                    check(System.nanoTime() - started < 35_000_000_000L) { "Tooltip UI smoke timed out" }
                    renderFrame(1f / 60f)
                    val step = steps.firstOrNull() ?: run { Gdx.app.exit(); return }
                    if (deadline == 0L) deadline = System.nanoTime() + (step.delay * 1_000_000_000L).toLong()
                    if (System.nanoTime() >= deadline) {
                        steps.removeFirst(); deadline = 0L; step.action()
                    }
                } catch (error: Throwable) { failure = error; Gdx.app.exit() }
            }
            private fun step(delay: Float = 0f, action: () -> Unit) { steps.add(Step(delay, action)) }
            private fun prepare() {
                requireNotNull(HeroAbilityHelp.guide("EGG")) { "EGG guide must be copied before running the complete UI smoke" }
                var incoming: ((GameServerMessage) -> Unit)? = null
                val transport = object : OnlineGameTransport {
                    override fun connect(url: String, onOpen: () -> Unit) = onOpen()
                    override fun send(message: String) { sent.add(message) }
                    override fun close() {}
                    override fun close(finalMessage: String?) { finalMessage?.let(sent::add) }
                }
                session = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, _ -> incoming = message; transport })
                session.connect()
                fun emit(type: String, payload: String, version: Long? = 1) {
                    incoming!!(GameProtocol.decode("""{"protocol_version":1,"type":"$type","request_id":null,"match_id":"help","state_version":$version,"payload":$payload}"""))
                }
                emit("Authenticated", "{}", null)
                val initial = """{"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":false,
                    "pieces":[
                    {"id":1,"side":"WHITE","body":"ROOK","hero_id":"PUDGE","position":{"row":1,"column":1},"cooldown":0,"ultimate_charge":7,"abilities":[
                    {"id":"HOOK","display_name":"Крюк","selection":"SQUARE","available":true},{"id":"EBISU_LUCK","display_name":"Испытать удачу","selection":"NONE","available":true}]},
                    {"id":2,"side":"WHITE","body":"BISHOP","hero_id":"ARES","position":{"row":2,"column":3},"abilities":[{"id":"SPEAR","display_name":"Копьё","selection":"SQUARE","available":true}]},
                    {"id":3,"side":"WHITE","body":"BISHOP","hero_id":"GINSENG","position":{"row":3,"column":5},"abilities":[
                    {"id":"DISPLACE","display_name":"Сдвиг","selection":"SQUARE","available":true},{"id":"COPY_SPELL","display_name":"Копирование","selection":"SQUARE","available":true},
                    {"id":"HOOK","display_name":"Крюк","selection":"SQUARE","available":true,"borrowed":true}]},
                    {"id":4,"side":"BLACK","body":"ROOK","hero_id":"PUDGE","position":{"row":5,"column":6},"resources_visible":false,"cooldown":4321,"ultimate_charge":9876},
                    {"id":5,"side":"WHITE","body":"EGG","hero_id":"PHOENIX","position":{"row":4,"column":1}},
                    {"id":6,"side":"WHITE","body":"BISHOP","hero_id":"LUMESHARD","position":{"row":0,"column":2},"cooldown":2,"ultimate_charge":3,
                    "abilities":[{"id":"LASER","display_name":"Луч","selection":"SQUARE","available":false,"code":"ABILITY_COOLDOWN"},{"id":"TELEPORT","display_name":"Телепорт","selection":"SQUARE","available":true}]}],
                    "clock":{"white_ns":99000000000,"black_ns":99000000000},"outcome":{"finished":false}}"""
                emit("Snapshot", initial)
                online = OnlineMatchScreen(assets, navigation, session)
                online.resize(1600, 900); online.show()
                stage = online.stage; renderFrame = online::render
                step {
                    assertNull(session.selectedPiece)
                    assertNull(stage.root.findActor("online-sidebar-4"))
                    assertNull(stage.root.findActor("online-sidebar-3-extra-0"))
                    assertTrue(actor("online-sidebar-6").localToStageCoordinates(Vector2()).y > 200f)
                    session.select(6)
                }
                step {
                    capture("sidebar")
                    for (suffix in listOf("cooldown", "ultimate-charge")) {
                        val lower = actor("online-hud-$suffix") as Label
                        assertEquals(lower.text.toString(), (actor("online-sidebar-6-$suffix") as Label).text.toString())
                    }
                    for (slot in 0..1) {
                        val lower = actor("online-hud-skill-$slot") as Button
                        assertEquals(lower.isDisabled, (actor("online-sidebar-6-skill-$slot") as Button).isDisabled)
                    }
                    session.select(3)
                    session.selectAbility("DISPLACE")
                }
                step {
                    val before = sent.toList()
                    val last = actor("online-sidebar-6")
                    val controls = actor("Обычное перемещение")
                    assertTrue(last.localToStageCoordinates(Vector2()).y >
                        controls.localToStageCoordinates(Vector2(0f, controls.height)).y)
                    assertTrue(last.localToStageCoordinates(Vector2(last.width, 0f)).x < BoardGeometry().x)
                    captureSmallMatch()
                    hover("online-sidebar-1-portrait")
                    click(actor("online-sidebar-1-portrait"))
                    assertPopupContains("Эбису")
                    hover("online-sidebar-1-skill-1")
                    click(actor("online-sidebar-1-skill-1"))
                    assertFalse((actor("online-sidebar-1-skill-1") as Button).isChecked)
                    assertEquals(3, session.selectedPiece)
                    assertEquals("DISPLACE", session.selectedAbility)
                    assertEquals(before, sent)
                    hover("online-sidebar-6-skill-0")
                }
                step(.55f) {
                    assertPopupContains("Перезарядка")
                    assertFalse(popupText().contains(" · Q"))
                    session.select(1)
                }
                step { hover("online-hero-portrait") }
                step(.55f) {
                    assertPopupContains("Эбису")
                    capture("pudge-overview")
                    hover("online-hud-skill-1")
                }
                step(.55f) {
                    assertPopupContains("Испытать удачу")
                    assertFalse(popupText().contains("Проглотить"))
                    capture("pudge-ultimate")
                    val before = sent.size
                    click(actor("online-hud-skill-1"))
                    assertTrue("Hover popup must not consume skill clicks", sent.size > before)
                    assertTrue(sent.last().contains("CastAbility"))
                    session.select(2)
                }
                step {
                    assertNoPopup()
                    assertTrue((actor("online-hud-skill-1") as Button).isDisabled)
                    hover("online-hud-skill-1")
                }
                step(.55f) {
                    assertPopupContains("Забрать с собой")
                    assertPopupContains("Пассивный")
                    capture("ares-passive")
                    val before = sent.toList()
                    click(actor("online-hud-skill-1"))
                    assertEquals(before, sent)
                    session.select(3)
                }
                step { assertNoPopup(); hover("online-hud-extra-0") }
                step(.55f) {
                    assertPopupContains("Копия:")
                    assertPopupContains("Эбису")
                    assertPopupContains("без обычной перезарядки")
                    assertFalse(popupText().contains("Перезарядка:"))
                    capture("borrowed-hook")
                    session.select(5)
                }
                step { assertNoPopup(); hover("online-hud-skill-1") }
                step(.55f) {
                    assertPopupContains("Яйцо")
                    assertEquals("hero-help-popup", popup().name)
                    assertTrue((actor("online-hud-skill-1") as Button).isDisabled)
                    capture("actual-body")
                    session.select(4)
                }
                step { assertNoPopup(); hover("online-hud-skill-0") }
                step(.55f) {
                    assertPopupContains(requireNotNull(HeroAbilityHelp.resolve("PUDGE", 0, "HOOK", HelpContext.ONLINE)).title)
                    assertFalse(popupText().contains("4321"))
                    assertFalse(popupText().contains("9876"))
                    assertTrue((actor("online-hud-skill-0") as Button).isDisabled)
                    capture("opponent-readonly")
                    session.select(1)
                }
                step { assertNoPopup(); hover("online-hud-skill-0"); click(actor("online-menu")) }
                step(.55f) {
                    assertNoPopup()
                    assertTrue(actor("online-pause-menu").isVisible)
                    Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE)
                    hover("online-hud-skill-0")
                }
                step(.55f) {
                    assertPopupContains(requireNotNull(HeroAbilityHelp.resolve("PUDGE", 0, "HOOK", HelpContext.ONLINE)).title)
                    session.connect()
                }
                step {
                    assertTrue((actor("online-sidebar-1-skill-0") as Button).isDisabled)
                    emit("Authenticated", "{}", null)
                    val captured = JsonReader().parse(initial)
                    captured.get("pieces").remove(1)
                    emit("Snapshot", captured.toJson(JsonWriter.OutputType.json), 2)
                }
                step {
                    assertFalse((actor("online-sidebar-1-skill-0") as Button).isDisabled)
                    assertNull(stage.root.findActor("online-sidebar-2"))
                    val portrait = actor("online-sidebar-3-portrait")
                    val top = portrait.localToStageCoordinates(Vector2(0f, portrait.height)).y
                    val next = actor("online-sidebar-1-portrait").localToStageCoordinates(Vector2()).y
                    assertEquals(12f, next - top, .1f)
                    emit("Snapshot", initial, 1)
                    capture("sidebar-capture")
                }
                step {
                    assertNull(stage.root.findActor("online-sidebar-2"))
                    emit("Snapshot", initial.replace("\"id\":2,", "\"id\":9,"), 3)
                }
                step {
                    assertNotNull(actor("online-sidebar-9"))
                    session.select(1)
                }
                step { hover("online-sidebar-1-skill-1") }
                step(.55f) {
                    assertPopupContains("Испытать удачу")
                    online.hide()
                    assertNoPopup()
                }
                step(.55f) {
                    assertNoPopup()
                    online.show()
                    hover("online-hud-skill-1")
                    online.hide(); online.dispose(); onlineDisposed = true
                    renderFrame = {}
                }
                step(.55f) {
                    assertNoPopup()
                    val screen = MatchScreen(LocalGameSession.preview(), assets, false, navigation)
                    local = screen
                    screen.resize(1600, 900); screen.show()
                    stage = screen.stage; renderFrame = screen::render
                    val point = BoardGeometry().anchor(model.Position(0, 0))
                    clickStagePoint(point.x, point.y)
                }
                step { hover("hud-skill-1") }
                step(.55f) {
                    assertPopupContains("Проглотить")
                    assertFalse(popupText().contains("Испытать удачу"))
                    capture("local-pudge-ultimate")
                    local?.hide(); local?.dispose(); local = null
                    setupEdges()
                }
                for (corner in 0..4) {
                    step { edgeHelp?.hide(); hover("edge-$corner") }
                    step(.55f) {
                        assertPopupContains("Копьё")
                        assertPopupFits()
                        if (corner < 4) assertNormalFont()
                        capture("edge-$corner")
                    }
                }
                step { edgeHelp?.hide(); hover("long-yarn") }
                step(.55f) {
                    assertPopupContains(requireNotNull(HeroAbilityHelp.resolve("KIKIMORA", 0, "YARN", HelpContext.ONLINE)).title)
                    assertNormalFont()
                    capture("long-yarn")
                }
                step {
                    val popup = popup()
                    val container = popup.parent
                    val hit = stage.hit(container.x + container.width / 2f, container.y + container.height / 2f, true)
                    assertFalse(hit != null && hit.isDescendantOf(container))
                    edgeHelp?.hide(); assertNoPopup()
                }
            }
            private fun setupEdges() {
                val skin = Skin()
                skin.add("small", Label.LabelStyle(assets.small, Color.WHITE))
                skin.add("default", TextButton.TextButtonStyle().apply {
                    font = assets.font; fontColor = Color.WHITE
                    up = TextureRegionDrawable(TextureRegion(assets.pixel)).tint(Color.DARK_GRAY)
                })
                edgeSkin = skin
                val surface = Stage(FitViewport(1600f, 900f))
                edgeStage = surface; surface.viewport.update(1600, 900, true)
                stage = surface; Gdx.input.inputProcessor = surface
                val help = AbilityHelpTooltip(assets, skin)
                edgeHelp = help
                val entry = requireNotNull(HeroAbilityHelp.resolve("ARES", 0, "SPEAR", HelpContext.ONLINE))
                listOf(8f to 8f, 1552f to 8f, 8f to 852f, 1552f to 852f).forEachIndexed { index, (x, y) ->
                    val button = TextButton("$index", skin).apply { name = "edge-$index"; setBounds(x, y, 40f, 40f) }
                    help.attach(button, entry, entry.title, 0)
                    surface.addActor(button)
                }
                val longButton = TextButton("Long", skin).apply { name = "edge-4"; setBounds(780f, 430f, 80f, 40f) }
                help.attach(longButton, entry.copy(description = entry.description.repeat(5), details = entry.details + entry.details + entry.details), entry.title, 0)
                surface.addActor(longButton)
                val yarn = requireNotNull(HeroAbilityHelp.resolve("KIKIMORA", 0, "YARN", HelpContext.ONLINE))
                val yarnButton = TextButton("Yarn", skin).apply { name = "long-yarn"; setBounds(1450f, 200f, 80f, 40f) }
                help.attach(yarnButton, yarn, yarn.title, 0)
                surface.addActor(yarnButton)
                renderFrame = { delta ->
                    Gdx.gl.glClearColor(.06f, .08f, .10f, 1f); Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
                    surface.act(delta); surface.draw()
                }
            }
            private fun actor(name: String): Actor = requireNotNull(stage.root.findActor(name)) { "Missing actor $name" }
            private fun all(actor: Actor): List<Actor> = listOf(actor) + if (actor is Group) actor.children.flatMap(::all) else emptyList()
            private fun popup(): Table = requireNotNull(all(stage.root).filterIsInstance<Table>().firstOrNull {
                it.name == "ability-help-popup" || it.name == "hero-help-popup"
            }) { "Hover popup was not shown by Timer" }
            private fun popupText(): String = all(popup()).filterIsInstance<Label>().joinToString("\n") { it.text.toString() }
            private fun assertPopupContains(text: String) {
                assertTrue("Expected '$text' in tooltip: ${popupText()}", popupText().contains(text))
                assertFalse(popupText().contains("Цена:"))
                assertFalse(popupText().contains("Стоимость:"))
                assertPopupFits()
            }
            private fun assertNoPopup() = assertFalse(all(stage.root).any { it.name == "ability-help-popup" || it.name == "hero-help-popup" })
            private fun assertNormalFont() {
                all(popup()).filterIsInstance<Label>().forEach {
                    assertTrue("Actual guide text must keep the normal 15 px font", it.fontScaleX / UiFonts.BASE_SCALE >= .999f)
                }
            }
            private fun assertPopupFits() {
                val popup = popup()
                val container = popup.parent
                assertTrue(container.x >= 0f && container.y >= 0f)
                assertTrue(container.x + container.width <= stage.width + .1f)
                assertTrue(container.y + container.height <= stage.height + .1f)
                all(popup).filterIsInstance<Label>().forEach {
                    assertTrue("Tooltip text clipped: ${it.text}", it.height + .2f >= it.prefHeight)
                }
            }
            private fun hover(name: String) {
                Gdx.input.inputProcessor.mouseMoved(20, 300)
                stage.act(0f)
                val target = actor(name)
                val point = target.localToStageCoordinates(Vector2(target.width / 2f, target.height / 2f))
                stage.stageToScreenCoordinates(point)
                Gdx.input.inputProcessor.mouseMoved(point.x.toInt(), point.y.toInt())
                stage.act(0f)
            }
            private fun click(target: Actor) {
                val point = target.localToStageCoordinates(Vector2(target.width / 2f, target.height / 2f))
                clickStagePoint(point.x, point.y)
            }
            private fun clickStagePoint(x: Float, y: Float) {
                val point = stage.stageToScreenCoordinates(Vector2(x, y))
                Gdx.input.inputProcessor.touchDown(point.x.toInt(), point.y.toInt(), 0, Input.Buttons.LEFT)
                Gdx.input.inputProcessor.touchUp(point.x.toInt(), point.y.toInt(), 0, Input.Buttons.LEFT)
            }
            private fun captureSmallMatch() {
                val buffer = FrameBuffer(Pixmap.Format.RGBA8888, 1280, 720, false)
                try {
                    HdpiUtils.setMode(HdpiMode.Pixels)
                    buffer.begin()
                    online.resize(buffer.width, buffer.height)
                    online.render(0f)
                    capture("sidebar-1280x720", buffer.width, buffer.height)
                } finally {
                    buffer.end()
                    buffer.dispose()
                    HdpiUtils.setMode(HdpiMode.Logical)
                    online.resize(Gdx.graphics.width, Gdx.graphics.height)
                    online.render(0f)
                }
            }
            private fun capture(name: String, width: Int = Gdx.graphics.backBufferWidth, height: Int = Gdx.graphics.backBufferHeight) {
                val image = Pixmap.createFromFrameBuffer(0, 0, width, height)
                try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/ability-help/$name.png"), image, 6, true) }
                finally { image.dispose() }
            }
            override fun dispose() {
                local?.hide(); local?.dispose()
                if (::online.isInitialized && !onlineDisposed) { online.hide(); online.dispose() }
                edgeHelp?.hide(); edgeStage?.dispose(); edgeSkin?.dispose()
                if (::assets.isInitialized) assets.dispose()
            }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Ability help hover smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
    }
}