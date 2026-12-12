package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.graphics.glutils.HdpiMode
import com.badlogic.gdx.graphics.glutils.HdpiUtils
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Dialog
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import game.draft.MatchDraft
import game.heroes.HeroType
import org.mobachess.assets.GameAssets
import org.mobachess.screen.DraftScreen
import org.mobachess.session.LocalDraftSession
import org.mobachess.screen.DraftPortraitActor
import org.mobachess.screen.DraftPortraitStyle
import org.mobachess.screen.OnlineDraftScreen
import org.mobachess.screen.HeroDetailsPane
import org.mobachess.screen.HeroesScreen
import org.mobachess.presentation.HeroCatalog
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.session.online.OnlineMatchPhase
import org.mobachess.transport.game.*

/** Опциональная настоящая GL-проверка: включается mobachess.draftUiSmoke=true. */
class OnlineDraftUiSmoke {
    @Test fun exitConfirmationPresenceReserveAndTerminalScreen() {
        assumeTrue(System.getProperty("mobachess.draftUiSmoke") == "true")
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            private var screen: OnlineDraftScreen? = null
            private var session: OnlineGameSession? = null
            override fun create() { assets = GameAssets() }
            override fun render() {
                try { checkFlow() } catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            private fun checkFlow() {
                var incoming: ((GameServerMessage) -> Unit)? = null
                var disconnect: ((String) -> Unit)? = null
                val sent = mutableListOf<String>()
                val transport = object : OnlineGameTransport {
                    override fun connect(url: String, onOpen: () -> Unit) = onOpen()
                    override fun send(message: String) { sent.add(message) }
                    override fun close() {}
                    override fun close(finalMessage: String?) { finalMessage?.let { sent.add(it) } }
                }
                val active = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, error ->
                    incoming = message; disconnect = error; transport
                })
                session = active
                var menus = 0
                val navigation = object : ScreenNavigation {
                    override fun menu() { menus++ }
                    override fun heroes() {}
                    override fun localMatch() {}
                    override fun sandbox() {}
                    override fun match(session: GameSession) {}
                }
                val ui = OnlineDraftScreen(assets, navigation, active)
                screen = ui
                ui.resize(1600, 900); ui.show()
                fun emit(type: String, payload: String, version: Long? = 8, request: String? = null) {
                    incoming!!(GameProtocol.decode("""{"protocol_version":1,"type":"$type","request_id":${request?.let { "\"$it\"" } ?: "null"},"match_id":"draft","state_version":$version,"payload":$payload}"""))
                }
                fun draw() { ui.render(1f / 60) }
                fun all(actor: Actor): List<Actor> = listOf(actor) + if (actor is Group) actor.children.flatMap(::all) else emptyList()
                fun button(text: String): TextButton = all(ui.stage.root).filterIsInstance<TextButton>().first { it.text.toString() == text && generateSequence<Actor>(it) { actor -> actor.parent }.all { actor -> actor.isVisible } }
                fun click(actor: Actor, mouseButton: Int = Input.Buttons.LEFT) {
                    val position = actor.localToStageCoordinates(Vector2(actor.width / 2, actor.height / 2))
                    actor.stage.stageToScreenCoordinates(position)
                    val input = Gdx.input.inputProcessor
                    input.touchDown(position.x.toInt(), position.y.toInt(), 0, mouseButton)
                    input.touchUp(position.x.toInt(), position.y.toInt(), 0, mouseButton)
                }
                fun hero(id: String): DraftPortraitActor = ui.stage.root.findActor("online-hero-$id")
                fun verifyPool() {
                    assertEquals(DraftPortraitStyle.ALLY, hero("PHOENIX").frame?.style)
                    assertEquals(DraftPortraitStyle.ENEMY, hero("SUN_WUKONG").frame?.style)
                    assertEquals(DraftPortraitStyle.BANNED, hero("FAUN").frame?.style)
                    assertTrue(hero("FAUN").color.r < hero("PHOENIX").color.r)
                    assertTrue(hero("PHOENIX").color.r < hero("ZEUS").color.r)
                    assertEquals(com.badlogic.gdx.graphics.Color.WHITE, hero("ZEUS").color)
                    assertNull(hero("ZEUS").frame)
                }
                fun verifyTeaser() {
                    val teaser = checkNotNull(ui.stage.root.findActor<Actor>("draft-knight-teaser"))
                    assertEquals(com.badlogic.gdx.scenes.scene2d.Touchable.disabled, teaser.touchable)
                    val snapshot = active.draftState
                    val commandCount = sent.size
                    val disabled = ui.stage.root.findActor<Button>("online-confirm").isDisabled
                    for (mouseButton in listOf(Input.Buttons.LEFT, Input.Buttons.RIGHT, Input.Buttons.MIDDLE)) {
                        click(teaser, mouseButton); draw()
                        assertEquals(commandCount, sent.size)
                        assertSame(snapshot, active.draftState)
                        assertEquals(disabled, ui.stage.root.findActor<Button>("online-confirm").isDisabled)
                        assertTrue(all(ui.stage.root).filterIsInstance<Dialog>().isEmpty())
                    }
                    assertTrue(snapshot!!.catalog.none { it.id == "KRAMPUS" })
                    assertTrue(snapshot.availableHeroes.none { it == "KRAMPUS" })
                }
                fun press(keycode: Int) {
                    Gdx.input.inputProcessor.keyDown(keycode)
                    Gdx.input.inputProcessor.keyUp(keycode)
                }
                fun screenshot(name: String) {
                    val pixmap = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
                    try { PixmapIO.writePNG(Gdx.files.absolute(System.getProperty("mobachess.draftUiCapture") + "/$name.png"), pixmap, -1, true) }
                    finally { pixmap.dispose() }
                }
                emit("Authenticated", "{}", null)
                emit("MatchFound", """{"side":"WHITE","rules_scope":"draft-v1","phase":"SELECTION","player_names":{"WHITE":"PlayerOne","BLACK":"ТестовыйСоперник"}}""")
                emit("DraftPresence", """{"player_side":"WHITE","connected":true,"reconnect_remaining_ms":null}""")
                emit("DraftPresence", """{"player_side":"BLACK","connected":true,"reconnect_remaining_ms":null}""")
                val catalog = game.draft.MatchDraft().snapshot.catalog()
                val catalogJson = catalog.heroes().joinToString { hero ->
                    val role = game.draft.DraftRole.of(catalog.definition(hero)).name
                    """{"id":"${hero.name}","display_name":"${hero.name}","role":"$role"}"""
                }
                val v3 = listOf(
                    "BLACK BAN", "WHITE BAN", "BLACK PICK", "WHITE PICK", "BLACK BAN", "WHITE BAN",
                    "WHITE PICK", "BLACK PICK", "BLACK PICK", "WHITE PICK", "WHITE BAN", "BLACK BAN",
                    "WHITE PICK", "BLACK PICK", "BLACK PICK", "WHITE PICK"
                )
                val sequence = MatchDraft.order().map { "${it.side()} ${it.kind()}" }
                fun payload(steps: List<String>, completed: List<String> = emptyList(), penalty: Boolean = false,
                            restricted: Set<String> = emptySet()): String {
                    fun stepJson(index: Int): String {
                        val (side, kind) = steps[index].split(' ')
                        return "\"side\":\"$side\",\"kind\":\"$kind\""
                    }
                    val order = steps.indices.joinToString { "{${stepJson(it)}}" }
                    val actions = completed.mapIndexed { i, id ->
                        """{"index":$i,${stepJson(i)},"hero_id":"$id","automatic":false,"elapsed_ms":500}"""
                    }
                    fun ids(names: List<String>) = names.joinToString { "\"$it\"" }
                    fun done(kind: String) = ids(completed.filterIndexed { i, _ -> steps[i].endsWith(kind) })
                    val available = if (steps[completed.size].startsWith("WHITE")) {
                        catalog.heroes().map { it.name }.filterNot { it in completed || it in restricted }
                    } else emptyList()
                    val initial = completed.isEmpty()
                    val actionMs = if (completed.size == 1) 0 else 20000
                    val whiteReserveMs = if (initial) 60000 else 29000
                    return """{"player_names":{"WHITE":"PlayerOne","BLACK":"ТестовыйСоперник"},"phase":"SELECTION","step":${completed.size},
                      "viewer_side":"WHITE","expected":{${stepJson(completed.size)}},"catalog":[$catalogJson],
                      "quotas":{"PAWN":2,"BISHOP":1,"KNIGHT":1,"ROOK":1},"order":[$order],"bans":[${done("BAN")}],
                      "rosters":{"WHITE":[${done("WHITE PICK")}],"BLACK":[${done("BLACK PICK")}]},"available_heroes":[${ids(available)}],
                      "assignments":[],"placement_targets":{},"resign_counts_as_loss":$penalty,
                      "clocks":{"action_ms":$actionMs,"reserve_ms":{"WHITE":$whiteReserveMs,"BLACK":60000},"preparation_ms":0},"actions":[${actions.joinToString()}]}"""
                }
                fun verifyBranches(steps: List<String>, completed: Int = 0) {
                    var previousY = Float.MAX_VALUE
                    steps.forEachIndexed { index, expected ->
                        val actor = ui.stage.root.findActor<Actor>("draft-step-${index + 1}")
                        assertEquals(expected.startsWith("WHITE"), actor.x < 1335f)
                        assertTrue(actor.y < previousY)
                        previousY = actor.y
                        if (index < completed) assertTrue(actor is org.mobachess.screen.DraftPortraitActor)
                        else assertEquals(if (expected.endsWith("BAN")) "БАН" else "ПИК", (actor as Label).text.toString())
                    }
                }
                val oldBans = listOf("WHITE BAN", "BLACK BAN")
                val v1 = oldBans + listOf(
                    "BLACK PICK", "WHITE PICK", "WHITE PICK", "BLACK PICK", "BLACK BAN", "WHITE BAN",
                    "WHITE PICK", "BLACK PICK", "BLACK PICK", "WHITE PICK", "WHITE BAN", "BLACK BAN",
                    "WHITE PICK", "BLACK PICK"
                )
                val v2 = oldBans + v3.drop(2)
                val v4 = v3.take(10) + listOf(
                    "BLACK BAN", "WHITE BAN", "BLACK PICK", "WHITE PICK", "WHITE PICK", "BLACK PICK"
                )
                listOf(v1, v2, v3, v4).forEachIndexed { index, order ->
                    emit("DraftSnapshot", payload(order), version = 3L + index)
                    draw()
                    verifyBranches(order)
                }
                emit("DraftSnapshot", payload(sequence), version = 7)
                draw()
                verifyBranches(sequence)
                click(hero("ZEUS")); draw()
                assertTrue(ui.stage.root.findActor<Button>("online-confirm").isDisabled)
                screenshot("black-first-ban")
                val selectionPayload = payload(sequence, listOf("FAUN"))
                emit("DraftSnapshot", selectionPayload)
                draw()
                verifyBranches(sequence, completed = 1)
                assertEquals(DraftPortraitStyle.BANNED, hero("FAUN").frame?.style)
                verifyTeaser()
                screenshot("krampus-teaser")
                val knights = catalog.heroes().filter { game.draft.DraftRole.of(catalog.definition(it)).name == "KNIGHT" }
                val frames = (1..5).map { ui.stage.root.findActor<Actor>("draft-knight-slot-$it") }
                knights.forEachIndexed { index, id ->
                    val hero = ui.stage.root.findActor<Actor>("online-hero-${id.name}")
                    val frame = frames[index]
                    assertTrue(hero.x >= frame.x && hero.x + hero.width <= frame.x + frame.width)
                }
                assertTrue(all(ui.stage.root).filterIsInstance<Label>().any { it.text.contains("Запас • Белые") })
                click(ui.stage.root.findActor<Actor>("online-hero-ZEUS")); draw()
                assertFalse(ui.stage.root.findActor<Button>("online-confirm").isDisabled)
                assertTrue(ui.stage.root.findActor<Label>("draft-art-opponent-name").text.contains("ТестовыйСоперник"))
                // Каталог открывает тот же компонент через настоящий портрет, как пользователь.
                var catalogMenus = 0
                val catalogNavigation = object : ScreenNavigation by navigation {
                    override fun menu() { catalogMenus++ }
                }
                captureHeroNameplates(assets)
                val heroes = HeroesScreen(assets, catalogNavigation, HeroCatalog())
                try {
                    heroes.resize(1600, 900); heroes.show()
                    fun drawHeroes() { heroes.render(1f / 60) }
                    fun captureHeroes(name: String, width: Int = 1600, height: Int = 900) {
                        val buffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
                        try {
                            HdpiUtils.setMode(HdpiMode.Pixels)
                            buffer.begin()
                            heroes.resize(width, height)
                            repeat(2) { drawHeroes() }
                            val image = Pixmap.createFromFrameBuffer(0, 0, width, height)
                            try { PixmapIO.writePNG(Gdx.files.absolute(System.getProperty("mobachess.draftUiCapture") + "/$name.png"), image, 6, true) }
                            finally { image.dispose(); buffer.end() }
                        } finally { buffer.dispose(); HdpiUtils.setMode(HdpiMode.Logical) }
                        heroes.resize(1600, 900)
                        drawHeroes()
                    }
                    drawHeroes()
                    press(Input.Keys.TAB)
                    assertSame("Tab выбирает возврат в меню", heroes.stage.root.findActor<Actor>("back"), heroes.stage.keyboardFocus)
                    Gdx.input.inputProcessor.keyDown(Input.Keys.ENTER); drawHeroes()
                    assertEquals("Нажатие ждёт отпускания клавиши", 0, catalogMenus)
                    Gdx.input.inputProcessor.keyUp(Input.Keys.ENTER); drawHeroes()
                    assertEquals("Enter вызывает меню один раз", 1, catalogMenus)
                    press(Input.Keys.SPACE); drawHeroes()
                    assertEquals("Space вызывает меню один раз", 2, catalogMenus)
                    assertNull(heroes.stage.root.findActor<Actor>("local"))
                    captureHeroes("catalog-1600")
                    val hovered = heroes.stage.root.findActor<Button>("hero-BOUNTY_CROW")
                    val hoverPoint = hovered.localToStageCoordinates(Vector2(hovered.width / 2f, hovered.height / 2f))
                    heroes.stage.stageToScreenCoordinates(hoverPoint)
                    Gdx.input.inputProcessor.mouseMoved(hoverPoint.x.toInt(), hoverPoint.y.toInt())
                    drawHeroes()
                    assertTrue("Портрет реагирует на наведение", hovered.isOver)
                    captureHeroes("catalog-hover-1600")
                    captureHeroes("catalog-narrow", 1000, 800)
                    click(heroes.stage.root.findActor<Actor>("hero-SHIVA"))
                    repeat(40) { drawHeroes() }
                    assertTrue(heroes.detailOpen)
                    val visibleBacks = all(heroes.stage.root).filter { it.name == "back" && generateSequence(it) { actor -> actor.parent }.all { actor -> actor.isVisible } }
                    assertEquals("В описании один доступный возврат", 1, visibleBacks.size)
                    captureHeroes("description-1600")
                    captureHeroes("description-narrow", 1000, 800)
                    val scrollBeforeResize = heroes.stage.root.findActor<HeroDetailsPane>("hero-description")
                    scrollBeforeResize.scrollY = 108f
                    scrollBeforeResize.updateVisualScroll()
                    captureHeroes("description-narrow-scrolled", 1000, 800)
                    assertEquals("Изменение размера сохраняет прокрутку", 108f, heroes.stage.root.findActor<HeroDetailsPane>("hero-description").scrollY, .01f)
                    verifyScroll(heroes.stage.root.findActor("hero-description"), ::drawHeroes)
                    screenshot("catalog-hero-details")
                    Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE)
                    repeat(30) { drawHeroes() }
                    assertFalse(heroes.detailOpen)
                    assertNull(heroes.stage.scrollFocus)
                    assertSame("После Esc фокус на доступном возврате", heroes.stage.root.findActor<Actor>("back"), heroes.stage.keyboardFocus)
                    assertTrue(heroes.stage.root.findActor<Button>("hero-SHIVA").isChecked)
                    captureHeroes("catalog-selected-1600")
                    click(heroes.stage.root.findActor<Actor>("hero-SHIVA"))
                    repeat(40) { drawHeroes() }
                    assertEquals(0f, heroes.stage.root.findActor<HeroDetailsPane>("hero-description").scrollY, .01f)
                    for (keycode in listOf(Input.Keys.ENTER, Input.Keys.SPACE)) {
                        if (!heroes.detailOpen) {
                            click(heroes.stage.root.findActor<Actor>("hero-SHIVA"))
                            repeat(40) { drawHeroes() }
                        }
                        repeat(3) { press(Input.Keys.TAB) }
                        assertSame("Tab не выбирает скрытое меню", heroes.stage.root.findActor<Actor>("back"), heroes.stage.keyboardFocus)
                        Gdx.input.inputProcessor.keyDown(keycode); drawHeroes()
                        assertTrue("Описание открыто до отпускания клавиши", heroes.detailOpen)
                        Gdx.input.inputProcessor.keyUp(keycode); drawHeroes()
                        assertFalse("Enter/Space возвращает в каталог", heroes.detailOpen)
                        assertSame("Возврат восстанавливает рабочий фокус", heroes.stage.root.findActor<Actor>("back"), heroes.stage.keyboardFocus)
                        assertEquals("Клавиша возврата не активирует подлежащее меню", 2, catalogMenus)
                    }
                } finally { heroes.hide(); heroes.dispose(); ui.show() }
                val beforeHelp = sent.size
                val beforeHelpState = active.draftState
                val helpTrigger = ui.stage.root.findActor<Button>("draft-hero-help")
                ui.stage.keyboardFocus = helpTrigger
                click(helpTrigger)
                repeat(30) { draw() }
                val help = all(ui.stage.root).filterIsInstance<Dialog>().single()
                assertEquals("hero-details-dialog", help.name)
                verifyScroll(help.findActor("hero-details-scroll"), ::draw)
                assertTrue(all(help).filterIsInstance<Label>().any { it.text.contains("Цепная молния") })
                assertEquals(beforeHelp, sent.size)
                assertSame(beforeHelpState, active.draftState)
                screenshot("hero-details")
                click(button("Закрыть")); repeat(30) { draw() }
                assertFalse(all(ui.stage.root).any { it.name == "hero-details-dialog" })
                assertSame(beforeHelpState, active.draftState)
                assertEquals(beforeHelp, sent.size)
                for (keycode in listOf(Input.Keys.ENTER, Input.Keys.SPACE)) {
                    ui.stage.keyboardFocus = helpTrigger
                    click(helpTrigger)
                    repeat(30) { draw() }
                    val modal = all(ui.stage.root).filterIsInstance<Dialog>().single()
                    val close = modal.findActor<Actor>("hero-details-close")
                    repeat(3) {
                        press(Input.Keys.TAB)
                        assertSame("Tab остаётся внутри модальной справки", close, ui.stage.keyboardFocus)
                    }
                    Gdx.input.inputProcessor.keyDown(keycode); draw()
                    assertTrue("Модальная справка ждёт отпускания клавиши", all(ui.stage.root).any { it === modal })
                    Gdx.input.inputProcessor.keyUp(keycode)
                    repeat(30) { draw() }
                    assertFalse("Клавиша закрывает справку и не открывает её повторно", all(ui.stage.root).any { it.name == "hero-details-dialog" })
                    assertSame("Закрытие возвращает прежний фокус", helpTrigger, ui.stage.keyboardFocus)
                    assertSame(beforeHelpState, active.draftState)
                    assertEquals("Клавиши справки не отправляют команды драфта", beforeHelp, sent.size)
                    assertEquals(0, menus)
                }
                println("HERO_DETAILS_KEYBOARD_OK catalog/menu/return, modal/tab/enter/space, focus restored, no underlying actions")
                screenshot("opponent-name")
                val guideSkin = com.badlogic.gdx.scenes.scene2d.ui.Skin().apply {
                    add("default", button("Покинуть драфт").style)
                    add("default", all(ui.stage.root).filterIsInstance<Label>().first().style)
                    add("small", all(ui.stage.root).filterIsInstance<Label>().first().style)
                }
                val itemHelp = org.mobachess.screen.ItemDetailsDialog(assets, guideSkin).show(ui.stage)
                repeat(30) { draw() }
                assertTrue(all(itemHelp).filterIsInstance<Label>().any { it.text.contains("Mannequin") })
                assertTrue(all(itemHelp).filterIsInstance<Label>().any { it.text.contains("Ginseng's Blessing") })
                screenshot("item-details")
                itemHelp.findActor<com.badlogic.gdx.scenes.scene2d.ui.ScrollPane>("item-details-scroll").scrollY = 10000f
                repeat(30) { draw() }
                screenshot("item-details-bottom")
                click(button("Закрыть")); repeat(30) { draw() }
                guideSkin.dispose()
                emit("DraftPresence", """{"player_side":"BLACK","connected":false,"reconnect_remaining_ms":45000}""")
                draw()
                assertTrue(active.draftPaused)
                assertTrue(ui.stage.root.findActor<Button>("online-confirm").isDisabled)
                val countBeforePausedClick = sent.size
                click(ui.stage.root.findActor<Button>("online-confirm")); draw()
                assertEquals(countBeforePausedClick, sent.size)
                val frozen = active.draftState
                val portrait = ui.stage.root.findActor<Actor>("online-hero-ZEUS")
                emit("DraftPresence", """{"player_side":"BLACK","connected":false,"reconnect_remaining_ms":44000}""")
                draw()
                assertSame(portrait, ui.stage.root.findActor<Actor>("online-hero-ZEUS"))
                assertSame(frozen, active.draftState)
                assertEquals(29000L, active.draftState!!.clocks.reserveMs[org.mobachess.match.state.OnlineSide.WHITE])
                assertTrue(all(ui.stage.root).filterIsInstance<Label>().any { it.text.contains("44 с") && it.text.contains("Часы остановлены") })
                screenshot("paused-presence")
                emit("DraftPresence", """{"player_side":"BLACK","connected":true,"reconnect_remaining_ms":null}""")
                draw()
                assertFalse(active.draftPaused)
                assertFalse(ui.stage.root.findActor<Button>("online-confirm").isDisabled)
                assertSame(frozen, active.draftState)
                // Серверный отказ гонки виден даже после clock-only snapshot.
                emit("CommandResult", """{"accepted":false,"code":"DRAFT_PAUSED"}""")
                emit("DraftSnapshot", selectionPayload)
                draw()
                assertTrue(all(ui.stage.root).filterIsInstance<Label>().any { it.text.contains("Отклонено: DRAFT_PAUSED") })
                screenshot("draft-rejection")
                emit("DraftPresence", """{"player_side":"BLACK","connected":false,"reconnect_remaining_ms":44000}""")
                draw()
                // Кнопка художественного экрана открывает реальное модальное окно.
                click(button("Покинуть драфт")); draw()
                val confirmation = all(ui.stage.root).filterIsInstance<Dialog>().single()
                assertEquals(800f, confirmation.x + confirmation.width / 2, 1f)
                assertEquals(450f, confirmation.y + confirmation.height / 2, 1f)
                assertFalse(sent.any { JsonReader().parse(it).getString("type") == "Resign" })
                screenshot("exit-confirmation")
                click(button("Остаться")); draw()
                assertEquals(0, menus)
                // Escape предлагает ту же отмену и ждёт серверного terminal event.
                Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE); draw()
                click(button("Отменить драфт")); draw()
                assertEquals(1, sent.count { JsonReader().parse(it).getString("type") == "Resign" })
                assertEquals(0, menus)
                assertTrue(active.draftResignPending)
                // Отказ старого сервера не исчезает молча; можно повторить явный выход.
                val request = JsonReader().parse(sent.last()).getString("request_id")
                emit("Error", """{"code":"MATCH_NOT_STARTED"}""", request=request)
                draw()
                assertFalse(active.draftResignPending)
                assertTrue(all(ui.stage.root).filterIsInstance<Label>().any { it.text.contains("MATCH_NOT_STARTED") })
                val opening = listOf("FAUN", "BOLOTNIK", "SUN_WUKONG", "PHOENIX")
                emit("DraftSnapshot", payload(sequence, opening, penalty = true, restricted = setOf("CLOWNGANGER")), 9)
                draw()
                assertTrue(active.draftPaused)
                verifyPool()
                emit("DraftPresence", """{"player_side":"BLACK","connected":true,"reconnect_remaining_ms":null}""")
                draw()
                assertFalse(active.draftPaused)
                verifyBranches(sequence, opening.size)
                verifyTeaser()
                assertEquals(DraftPortraitStyle.LOCKED, hero("CLOWNGANGER").frame?.style)
                click(hero("CLOWNGANGER"))
                draw()
                assertTrue(ui.stage.root.findActor<Button>("online-confirm").isDisabled)
                assertTrue(active.canDraftChoose("SHIVA"))
                click(hero("SHIVA"))
                draw()
                assertEquals(DraftPortraitStyle.SELECTED, hero("SHIVA").frame?.style)
                assertFalse(ui.stage.root.findActor<Button>("online-confirm").isDisabled)
                screenshot("selection-progress")
                click(ui.stage.root.findActor<Button>("online-confirm")); draw()
                assertEquals("DraftBan", JsonReader().parse(sent.last()).getString("type"))
                val chosenHeroes = opening + "SHIVA"
                emit("DraftSnapshot", payload(sequence, chosenHeroes, penalty = true), 10)
                draw()
                verifyBranches(sequence, chosenHeroes.size)
                assertEquals(DraftPortraitStyle.BANNED, hero("SHIVA").frame?.style)
                assertFalse(active.canDraftChoose("ZEUS"))
                click(hero("ZEUS"))
                draw()
                verifyPool()
                assertTrue(ui.stage.root.findActor<Button>("online-confirm").isDisabled)
                screenshot("selection-opponent")
                val later = chosenHeroes + listOf("LESHY", "ARES", "CLOWNGANGER", "ZEUS", "MOLEMINER")
                emit("DraftSnapshot", payload(sequence, later, penalty = true), 11)
                draw()
                assertEquals(DraftPortraitStyle.ENEMY, hero("ZEUS").frame?.style)
                assertEquals(DraftPortraitStyle.ALLY, hero("ARES").frame?.style)
                assertTrue(ui.stage.root.findActor<Button>("online-confirm").isDisabled)
                screenshot("selection-late")
                val beforeDoublePick = later + listOf("GINSENG", "CHRONOMLIN", "LUMESHARD")
                emit("DraftSnapshot", payload(sequence, beforeDoublePick, penalty = true, restricted = setOf("KIKIMORA")), 12)
                draw()
                val confirm = ui.stage.root.findActor<Button>("online-confirm")
                click(hero("PUDGE")); draw()
                assertFalse(confirm.isDisabled)
                click(confirm); draw()
                assertTrue(confirm.isDisabled)
                val firstPick = beforeDoublePick + "PUDGE"
                emit("DraftSnapshot", payload(sequence, firstPick, penalty = true, restricted = setOf("IZBA", "KIKIMORA")), 13)
                draw()
                verifyBranches(sequence, firstPick.size)
                assertEquals(DraftPortraitStyle.ALLY, hero("PUDGE").frame?.style)
                assertEquals(DraftPortraitStyle.LOCKED, hero("IZBA").frame?.style)
                assertEquals(DraftPortraitStyle.LOCKED, hero("KIKIMORA").frame?.style)
                assertTrue(confirm.isDisabled)
                click(hero("STRIX")); draw()
                assertFalse(confirm.isDisabled)
                screenshot("white-double-pick")
                click(confirm); draw()
                emit("DraftSnapshot", payload(sequence, firstPick + "STRIX", penalty = true), 14)
                draw()
                assertEquals(DraftPortraitStyle.ALLY, hero("STRIX").frame?.style)
                assertFalse(active.canDraftChoose("BOUNTY_CROW"))
                assertTrue(confirm.isDisabled)
                assertEquals(2, sent.count { JsonReader().parse(it).getString("type") == "DraftPick" })
                click(button("Покинуть драфт")); draw()
                assertTrue(all(ui.stage.root).filterIsInstance<Label>().any { it.text.contains("вам будет засчитано поражение") })
                assertEquals(1, sent.count { JsonReader().parse(it).getString("type") == "Resign" })
                screenshot("penalty-exit-confirmation")
                click(button("Остаться")); draw()
                assertEquals(1, sent.count { JsonReader().parse(it).getString("type") == "Resign" })
                click(button("Покинуть драфт")); draw()
                click(button("Выйти с поражением")); draw()
                assertEquals(2, sent.count { JsonReader().parse(it).getString("type") == "Resign" })
                emit("MatchCancelled", """{"reason":"DRAFT_RESIGNED_PENALTY","player_side":"WHITE"}""", 15)
                draw()
                assertEquals(OnlineMatchPhase.CANCELLED, active.matchPhase)
                assertFalse(all(ui.stage.root).any { it is Dialog })
                screenshot("cancelled")
                click(button("В меню")); assertEquals(1, menus)
                ui.dispose(); screen = null
                verifyLocalQuotas(navigation, { click(it) }, ::screenshot)
                // Технический выход при собственной потере связи не отправляет Resign.
                val second = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, error ->
                    incoming = message; disconnect = error; transport
                })
                session = second
                val disconnectedUi = OnlineDraftScreen(assets, navigation, second)
                screen = disconnectedUi
                disconnectedUi.resize(1600, 900); disconnectedUi.show()
                emit("Authenticated", "{}", null)
                emit("MatchFound", """{"side":"WHITE","rules_scope":"draft-v1","phase":"SELECTION"}""")
                emit("DraftPresence", """{"player_side":"WHITE","connected":true,"reconnect_remaining_ms":null}""")
                emit("DraftPresence", """{"player_side":"BLACK","connected":false,"reconnect_remaining_ms":45000}""")
                emit("DraftSnapshot", """{"phase":"PREPARATION","step":16,"viewer_side":"WHITE","expected":null,
                  "catalog":[{"id":"ZEUS","display_name":"Зевс","role":"ROOK"}],"quotas":{"ROOK":1},"order":[],
                  "bans":[],"rosters":{"WHITE":["ZEUS"],"BLACK":[]},"available_heroes":[],
                  "assignments":[{"hero_id":"ZEUS","side":"WHITE","square":{"row":0,"column":0}}],"placement_targets":{"ZEUS":[{"row":0,"column":7}]},
                  "clocks":{"action_ms":0,"reserve_ms":{"WHITE":29000,"BLACK":60000},"preparation_ms":15000},"actions":[]}""")
                disconnectedUi.render(1f / 60)
                assertTrue(disconnectedUi.stage.root.findActor<Button>("online-placement-ZEUS").isDisabled)
                assertTrue(disconnectedUi.stage.root.findActor<Button>("online-clear-placement").isDisabled)
                emit("DraftPresence", """{"player_side":"BLACK","connected":true,"reconnect_remaining_ms":null}""")
                disconnectedUi.render(1f / 60)
                val placement = disconnectedUi.stage.root.findActor<Button>("online-placement-ZEUS")
                assertFalse(placement.isDisabled)
                click(placement); disconnectedUi.render(1f / 60)
                assertFalse(disconnectedUi.stage.root.findActor<Button>("online-cell-0-7").isDisabled)
                emit("DraftPresence", """{"player_side":"BLACK","connected":false,"reconnect_remaining_ms":44000}""")
                disconnectedUi.render(1f / 60)
                assertTrue(disconnectedUi.stage.root.findActor<Button>("online-cell-0-7").isDisabled)
                disconnect!!("Connection closed (1006)")
                disconnectedUi.render(1f / 60)
                assertTrue(all(disconnectedUi.stage.root).filterIsInstance<Label>().any { it.text.contains("Пауза: восстанавливаем соединение") })
                Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE)
                val exit = all(disconnectedUi.stage.root).filterIsInstance<TextButton>().first { it.text.toString() == "В меню" }
                click(exit)
                assertEquals(2, menus)
                assertEquals(2, sent.count { JsonReader().parse(it).getString("type") == "Resign" })
            }
            private fun verifyLocalQuotas(navigation: ScreenNavigation, click: (Actor) -> Unit, capture: (String) -> Unit) {
                val draft = LocalDraftSession { 0L }
                fun choose(id: String) {
                    assertEquals(MatchDraft.Result.SUCCESS, draft.choose(HeroType.valueOf(id)))
                }
                listOf("BOUNTY_CROW", "CHRONOMLIN", "LUMESHARD", "BOLOTNIK", "IZBA",
                    "CLOWNGANGER", "GINSENG", "PUDGE", "PHOENIX", "ZEUS").forEach(::choose)
                val local = DraftScreen(assets, navigation, HeroCatalog(), draft)
                try {
                    local.resize(1600, 900)
                    local.show()
                    fun draw() = local.render(1f / 60)
                    fun portrait(id: String): DraftPortraitActor = local.stage.root.findActor("hero-$id")
                    val confirm = local.stage.root.findActor<Button>("confirm")
                    draw()
                    val pawns = setOf(HeroType.MOLEMINER, HeroType.SUN_WUKONG, HeroType.STRIX, HeroType.LESHY)
                    // Перед третьей парой банов обоим игрокам нужны по две пешки.
                    for (id in pawns) {
                        assertEquals(DraftPortraitStyle.LOCKED, portrait(id.name).frame?.style)
                        assertEquals(MatchDraft.Result.ROSTER_WOULD_BE_IMPOSSIBLE, draft.choose(id))
                    }
                    assertNull(portrait("FAUN").frame)
                    capture("local-protected-bans")
                    choose("FAUN")
                    choose("SHIVA")
                    draw()
                    assertEquals(pawns, draft.available().toSet())
                    for (id in listOf("ARES", "KIKIMORA")) {
                        assertEquals(DraftPortraitStyle.LOCKED, portrait(id).frame?.style)
                        click(portrait(id))
                        draw()
                        assertTrue(confirm.isDisabled)
                    }
                    pawns.forEach { assertNull(portrait(it.name).frame) }
                    click(portrait("STRIX"))
                    draw()
                    assertFalse(confirm.isDisabled)
                    capture("local-pawns-only")
                    click(confirm)
                    draw()
                    choose("LESHY")
                    draw()
                    assertNull(portrait("MOLEMINER").frame)
                    choose("MOLEMINER")
                    assertEquals(listOf(HeroType.SUN_WUKONG), draft.available())
                    choose("SUN_WUKONG")
                    assertEquals(MatchDraft.Phase.PREPARATION, draft.snapshot().phase())
                } finally {
                    local.hide()
                    local.dispose()
                }
            }

            /** Дробные жесты, wheel и drag обязаны остановиться ровно на последнем кадре ввода. */
            private fun verifyScroll(pane: HeroDetailsPane, draw: () -> Unit) {
                val nativeInput = Gdx.input
                var eventTime = System.nanoTime()
                // GestureDetector получает реальные интервалы событий и рассчитывает скорость drag.
                Gdx.input = object : Input by nativeInput {
                    override fun getCurrentEventTime() = eventTime
                }
                val input = Gdx.input.inputProcessor
                fun event() { eventTime += 16_666_667L }
                fun stationary() {
                    val position = pane.scrollY
                    val visible = pane.visualScrollY
                    assertEquals("Текст не должен догонять цель после жеста", position, visible, .01f)
                    repeat(90) { draw() }
                    assertEquals("Сдвиг без новых событий", position, pane.scrollY, .01f)
                    assertEquals("Видимый текст движется без новых событий", visible, pane.visualScrollY, .01f)
                }
                fun scroll(amount: Float) {
                    event()
                    assertTrue(input.scrolled(0f, amount))
                    draw()
                }
                try {
                    assertTrue("Нужно длинное описание", pane.maxY > 200f)
                    assertSame(pane, pane.stage.scrollFocus)
                    pane.scrollY = 100f
                    pane.updateVisualScroll()
                    draw()
                    val forward = listOf(.1f, .2f, .15f, .05f, .8f, .4f)
                    forward.forEach(::scroll)
                    assertEquals(100f + forward.sum() * 36f, pane.scrollY, .01f)
                    stationary()
                    val reverse = listOf(-.05f, -.1f, -.2f)
                    val beforeReverse = pane.scrollY
                    reverse.forEach(::scroll)
                    assertEquals(beforeReverse + reverse.sum() * 36f, pane.scrollY, .01f)
                    stationary()
                    val beforePrecise = pane.scrollY
                    scroll(.005f)
                    assertEquals(beforePrecise + .18f, pane.scrollY, .01f)
                    stationary()
                    scroll(-.005f)
                    assertEquals(beforePrecise, pane.scrollY, .01f)
                    val beforeWheel = pane.scrollY
                    scroll(1f)
                    assertEquals(beforeWheel + 36f, pane.scrollY, .01f)
                    scroll(-1f)
                    assertEquals(beforeWheel, pane.scrollY, .01f)
                    stationary()

                    pane.scrollY = pane.maxY / 2f
                    pane.updateVisualScroll()
                    draw()
                    val beforeDrag = pane.scrollY
                    val point = pane.localToStageCoordinates(Vector2(pane.width / 2f, pane.height / 2f))
                    pane.stage.stageToScreenCoordinates(point)
                    event(); input.touchDown(point.x.toInt(), point.y.toInt(), 0, Input.Buttons.LEFT)
                    event(); input.touchDragged(point.x.toInt(), point.y.toInt() - 40, 0); draw()
                    event(); input.touchDragged(point.x.toInt(), point.y.toInt() - 100, 0); draw()
                    event(); input.touchUp(point.x.toInt(), point.y.toInt() - 100, 0, Input.Buttons.LEFT); draw()
                    assertEquals("Перетаскивание следует за указателем", beforeDrag + 100f, pane.scrollY, 1f)
                    assertFalse("После отпускания нет fling", pane.isFlinging)
                    stationary()

                    scroll(1000f)
                    assertEquals(pane.maxY, pane.scrollY, .01f)
                    stationary()
                    scroll(-1000f)
                    assertEquals(0f, pane.scrollY, .01f)
                    stationary()
                    // Оставляем на середине: обычные обновления экрана не сбрасывают позицию.
                    scroll(3f)
                    stationary()
                    println("HERO_DETAILS_SCROLL_OK ${pane.name}: fractional/reverse/wheel/drag, stopped=${pane.scrollY}, visible=${pane.visualScrollY}")
                } finally { Gdx.input = nativeInput }
            }
            override fun dispose() { screen?.dispose(); session?.close(); assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Draft UI smoke"); setWindowedMode(1600, 900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
    }
}
