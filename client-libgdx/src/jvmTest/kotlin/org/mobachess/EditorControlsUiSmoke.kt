package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.Screen
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.graphics.glutils.HdpiMode
import com.badlogic.gdx.graphics.glutils.HdpiUtils
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.utils.JsonReader
import game.heroes.HeroRules
import model.Position
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.SandboxGroup
import org.mobachess.render.BoardGeometry
import org.mobachess.screen.MatchScreen
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.screen.menu.ControlCard
import org.mobachess.screen.sandbox.OnlineSandboxPanel
import org.mobachess.session.GameSession
import org.mobachess.session.LocalSandboxSession
import org.mobachess.session.SandboxSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.GameProtocol
import org.mobachess.transport.game.GameServerMessage
import org.mobachess.transport.game.OnlineGameTransport
import kotlin.math.roundToInt

/** Настоящие экраны/Scene2D и ввод, без пользовательских Preferences и сетевых серверов. */
object EditorControlsUiSmoke {
    private val navigation=object:ScreenNavigation {
        override fun menu() {}
        override fun heroes() {}
        override fun localMatch() {}
        override fun sandbox() {}
        override fun match(session:GameSession) {}
    }
    private class CountedSandbox(private val actual:SandboxSession=LocalSandboxSession()):SandboxSession by actual {
        var clears=0
        var turns=0
        override fun clearBoard() { clears++; actual.clearBoard() }
        override fun endTurn()=actual.endTurn().also { turns++ }
    }
    private class Ui(val screen:Screen,val stage:Stage) {
        init { screen.resize(1600,900); screen.show(); render() }
        fun render()=screen.render(.05f)
        inline fun <reified T:Actor> actor(name:String):T=stage.root.findActor(name) ?: error("Missing $name")
        private fun point(actor:Actor)=actor.localToStageCoordinates(Vector2(actor.width/2f,actor.height/2f))
            .also { stage.stageToScreenCoordinates(it) }
        fun down(name:String) {
            val p=point(actor(name))
            Gdx.input.inputProcessor.mouseMoved(p.x.roundToInt(),p.y.roundToInt())
            Gdx.input.inputProcessor.touchDown(p.x.roundToInt(),p.y.roundToInt(),0,Input.Buttons.LEFT)
            render()
        }
        fun up(name:String) {
            val p=point(actor(name))
            Gdx.input.inputProcessor.touchUp(p.x.roundToInt(),p.y.roundToInt(),0,Input.Buttons.LEFT)
            render()
        }
        fun click(name:String) { down(name); up(name) }
        fun key(code:Int) { Gdx.input.inputProcessor.keyDown(code); Gdx.input.inputProcessor.keyUp(code); render() }
        fun cell(row:Int,column:Int) {
            val at=BoardGeometry().anchor(Position(row,column))
            val p=stage.stageToScreenCoordinates(Vector2(at.x,at.y))
            Gdx.input.inputProcessor.touchDown(p.x.roundToInt(),p.y.roundToInt(),0,Input.Buttons.LEFT)
            Gdx.input.inputProcessor.touchUp(p.x.roundToInt(),p.y.roundToInt(),0,Input.Buttons.LEFT)
            render()
        }
        fun row(prefix:String,values:List<String>,selected:String) {
            assertEquals("Only one $prefix selection",1,values.count { actor<Button>(prefix+it).isChecked })
            assertTrue("Model selection $selected",actor<Button>(prefix+selected).isChecked)
            values.forEach { assertFalse("Released $prefix$it",actor<Button>(prefix+it).isPressed) }
        }
        fun capture(name:String,width:Int=1600,height:Int=900) {
            val buffer=FrameBuffer(Pixmap.Format.RGBA8888,width,height,false)
            try {
                HdpiUtils.setMode(HdpiMode.Pixels)
                buffer.begin(); screen.resize(width,height); render()
                val picture=Pixmap.createFromFrameBuffer(0,0,width,height)
                try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/editor-controls/$name.png"),picture,6,true) }
                finally { picture.dispose(); buffer.end() }
            } finally { buffer.dispose(); HdpiUtils.setMode(HdpiMode.Logical); screen.resize(1600,900); render() }
        }
        fun contrast(name:String) {
            val card=actor<ControlCard>(name)
            val caption=card.children.filterIsInstance<Label>().single()
            Gdx.input.inputProcessor.mouseMoved(1,1); render()
            assertEquals(card.style.fontColor,caption.style.fontColor)
            assertTrue("Dark title on cream",luminance(caption.style.fontColor)<.1)
            down(name)
            assertEquals(card.style.downFontColor,caption.style.fontColor)
            up(name)
            val selected=actor<ControlCard>(name)
            assertTrue(selected.isChecked)
            assertEquals(selected.style.checkedFontColor,selected.children.filterIsInstance<Label>().single().style.fontColor)
            assertTrue("Light title on selection",luminance(selected.style.checkedFontColor)>.7)
        }
        fun dispose() { screen.hide(); screen.dispose() }
    }
    private fun luminance(c:Color)=listOf(c.r,c.g,c.b).map { if(it<=.04045f) it/12.92 else Math.pow((it+.055)/1.055,2.4) }
        .let { it[0]*.2126+it[1]*.7152+it[2]*.0722 }

    private fun local(assets:GameAssets) {
        val session=CountedSandbox()
        val screen=MatchScreen(session,assets,ownsAssets=false,navigation=navigation)
        val ui=Ui(screen,screen.stage)
        try {
            val groups=SandboxGroup.entries.map { it.name }
            ui.row("sandbox-color-",listOf("WHITE","BLACK"),"WHITE")
            ui.row("sandbox-group-",groups,"FIGURES")
            for(group in groups) repeat(2) {
                ui.click("sandbox-group-$group"); ui.row("sandbox-group-",groups,group)
            }
            for(color in listOf("BLACK","WHITE","WHITE","BLACK")) {
                ui.click("sandbox-color-$color"); ui.row("sandbox-color-",listOf("WHITE","BLACK"),color)
            }
            ui.click("sandbox-group-FIGURES")
            ui.capture("local-normal")
            ui.contrast("sandbox-piece-Pawn")
            ui.capture("local-selected")
            ui.cell(3,0)
            assertNotNull(session.snapshot().pieceAt(Position(3,0)))
            repeat(2) {
                ui.click("sandbox-play")
                assertFalse(ui.actor<Button>("sandbox-play").isChecked)
            }
            val next=ui.actor<Button>("sandbox-next")
            ui.down("sandbox-next"); assertTrue(next.isPressed); assertEquals(0,session.turns)
            ui.capture("local-command-pressed")
            ui.up("sandbox-next"); assertEquals(1,session.turns); assertFalse(next.isChecked); assertFalse(next.isPressed)
            ui.click("sandbox-next"); assertEquals(2,session.turns); assertFalse(next.isChecked)
            next.isDisabled=true; ui.click("sandbox-next"); assertEquals(2,session.turns)
            ui.capture("local-command-disabled"); next.isDisabled=false
            repeat(2) { ui.click("sandbox-clear"); assertFalse(ui.actor<Button>("sandbox-clear").isChecked) }
            assertEquals(2,session.clears)
            assertNull(session.snapshot().pieceAt(Position(3,0)))
            ui.row("sandbox-color-",listOf("WHITE","BLACK"),"BLACK")
            ui.capture("local-fullhd",1920,1080)
            ui.capture("local-retina-2x",3200,1800)
        } finally { ui.dispose() }
    }
    private class OnlineWire {
        lateinit var incoming:(GameServerMessage)->Unit
        lateinit var failed:(String)->Unit
        val sent=mutableListOf<String>()
        val session=OnlineGameSession("wss://unused","ticket",{ it() },createTransport={ message,error ->
            incoming=message; failed=error
            object:OnlineGameTransport {
                override fun connect(url:String,onOpen:()->Unit)=onOpen()
                override fun send(message:String) { sent+=message }
                override fun close() {}
                override fun close(finalMessage:String?) {}
            }
        },sandbox=true)
        var version=1
        private val bodies=listOf("PAWN","KNIGHT","BISHOP","ROOK","QUEEN","KING")
        private val catalog=HeroRules.defaults().definitions().filter { it.type().name !in listOf("NONE","ILLUSION") && it.supportedBodies().single().simpleName.uppercase() in bodies }
            .map { """{"body":"${it.supportedBodies().single().simpleName.uppercase()}","hero_id":"${it.type().name}","title":"${it.displayName()}"}""" }
            .plus(bodies.map { """{"body":"$it","title":"$it"}""" }).joinToString(",")
        init { session.connect(); emit("Authenticated","{}"); snapshot(); check(session.connected && session.state!=null) { session.status } }
        fun emit(type:String,payload:String,request:String?=null) {
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"$type","request_id":${request?.let { "\"$it\"" } ?: "null"},"match_id":"editor-smoke","state_version":$version,"payload":$payload}"""))
        }
        fun snapshot(side: String = "WHITE", heroes: List<Int> = emptyList()) {
            val pieces = heroes.joinToString("") { id ->
                """,{"id":$id,"side":"WHITE","body":"PAWN","hero_id":"MOLEMINER",
                    "position":{"row":${id / 8},"column":${id % 8}},"resources_visible":${side == "WHITE"},"ultimate_charge":2}"""
            }
            emit("Snapshot","""{"phase":"ACTIVE","viewer_side":"$side","active_side":"$side","turn_number":1,"move_used":false,
            "pieces":[{"id":1,"side":"WHITE","body":"KING","position":{"row":0,"column":0}},
            {"id":2,"side":"BLACK","body":"KING","position":{"row":7,"column":7}}$pieces],"events":[],
            "sandbox":{"enabled":true,"unlimited":true,"catalog":[$catalog]},"clock":{"white_ns":99000000000,"black_ns":99000000000},"outcome":{"finished":false}}""")
        }
        fun count(type:String)=sent.count { JsonReader().parse(it).getString("type")==type }
        fun settle() {
            val request=JsonReader().parse(sent.last()).getString("request_id")
            version++
            emit("CommandResult","""{"accepted":true,"code":"SUCCESS","applied_version":$version}""",request)
            snapshot()
        }
    }
    private fun online(assets:GameAssets) {
        val wire=OnlineWire()
        val screen=OnlineMatchScreen(assets,navigation,wire.session)
        val ui=Ui(screen,screen.stage)
        try {
            val sidebar = ui.actor<Group>("online-hero-sidebar")
            fun show(side: String, ids: IntRange) {
                wire.version++
                wire.snapshot(side, ids.toList())
                ui.render()
                assertEquals(ids.take(5).map { "online-sidebar-$it" }, sidebar.children.map { it.name })
                assertEquals(!ids.isEmpty(), sidebar.isVisible)
            }
            show("WHITE", 3..13)
            fun displayedWidth(name: String): Float {
                val actor = ui.actor<Actor>(name)
                return actor.localToStageCoordinates(Vector2(actor.width, 0f)).x - actor.localToStageCoordinates(Vector2()).x
            }
            assertEquals(70.4f, displayedWidth("online-sidebar-3-portrait"), .1f)
            assertEquals(63.8f, displayedWidth("online-sidebar-3-skill-1"), .1f)
            assertEquals(25.3f, displayedWidth("online-sidebar-3-ultimate-charge"), .1f)
            show("BLACK", 3..13)
            assertNull(sidebar.findActor("online-sidebar-3-ultimate-charge"))
            ui.capture("sidebar-black-turn", 1280, 720)
            show("BLACK", 4..13)
            show("WHITE", 4..6)
            show("WHITE", IntRange.EMPTY)
            ui.click("online-sandbox-editor")
            val panel=ui.actor<OnlineSandboxPanel>("online-sandbox-panel")
            ui.capture("online-opening")
            assertTrue("Editor opens after click; connected=${wire.session.connected}",panel.isVisible)
            val groups=listOf("FIGURES","PAWN","KNIGHT","BISHOP","ROOK","SPECIAL")
            ui.row("sandbox-color-",listOf("WHITE","BLACK"),"WHITE")
            ui.row("sandbox-group-",groups,"FIGURES")
            for(group in groups) repeat(2) {
                ui.click("sandbox-group-$group"); ui.row("sandbox-group-",groups,group)
            }
            for(color in listOf("BLACK","WHITE","WHITE","BLACK")) {
                ui.click("sandbox-color-$color"); ui.row("sandbox-color-",listOf("WHITE","BLACK"),color)
            }
            ui.click("sandbox-group-FIGURES")
            ui.capture("online-normal")
            ui.down("sandbox-piece-PAWN")
            val card=ui.actor<ControlCard>("sandbox-piece-PAWN")
            assertEquals(card.style.downFontColor,card.children.filterIsInstance<Label>().single().style.fontColor)
            ui.capture("online-card-pressed")
            ui.up("sandbox-piece-PAWN"); assertFalse(panel.isVisible)
            ui.click("online-sandbox-editor")
            assertTrue(ui.actor<Button>("sandbox-piece-PAWN").isChecked)
            ui.capture("online-selected")
            ui.row("sandbox-color-",listOf("WHITE","BLACK"),"BLACK")
            ui.cell(3,0) // The modal keeps board input blocked.
            assertEquals(0,wire.count("SandboxPlace"))
            ui.click("sandbox-close"); ui.cell(3,0)
            assertEquals(1,wire.count("SandboxPlace"))
            val place=JsonReader().parse(wire.sent.last()).get("payload")
            assertEquals("BLACK",place.getString("side"))
            wire.settle(); ui.render()
            ui.click("online-sandbox-editor")
            repeat(2) { ui.click("sandbox-play"); assertFalse(panel.isVisible); ui.click("online-sandbox-editor") }
            assertNull(panel.placementHint)
            for((name,type) in listOf("sandbox-next" to "EndTurn","sandbox-resources" to "SandboxResetResources","sandbox-clear" to "SandboxClear")) {
                repeat(2) { attempt ->
                    ui.down(name)
                    assertTrue(ui.actor<Button>(name).isPressed)
                    assertEquals(attempt,wire.count(type))
                    if(name=="sandbox-clear" && attempt==0) ui.capture("online-command-pressed")
                    ui.up(name)
                    assertEquals(attempt+1,wire.count(type))
                    assertFalse(ui.actor<Button>(name).isChecked)
                    assertFalse(ui.actor<Button>(name).isPressed)
                    if(type!="EndTurn") {
                        assertTrue(wire.session.sandboxEditorPending)
                        listOf("sandbox-next","sandbox-resources","sandbox-clear").forEach { assertTrue(ui.actor<Button>(it).isDisabled) }
                        ui.click(name); assertEquals(attempt+1,wire.count(type))
                    }
                    wire.settle(); ui.render()
                }
            }
            assertTrue(wire.session.sandboxEditorStatus!!.contains("Доска очищена"))
            ui.capture("online-command-result")
            ui.row("sandbox-color-",listOf("WHITE","BLACK"),"BLACK")
            ui.row("sandbox-group-",groups,"FIGURES")
            ui.capture("online-fullhd",1920,1080)
            ui.capture("online-retina-2x",3200,1800)
            val before=wire.sent.size
            wire.failed("Smoke disconnect"); ui.render()
            assertTrue(ui.actor<Button>("sandbox-clear").isDisabled)
            ui.click("sandbox-clear"); assertEquals(before,wire.sent.size)
            ui.capture("online-disabled")
        } finally { ui.dispose() }
    }
    @JvmStatic fun main(args:Array<String>) {
        var failure:Throwable?=null
        Lwjgl3Application(object:ApplicationAdapter() {
            private lateinit var assets:GameAssets
            override fun create() { assets=GameAssets() }
            override fun render() {
                try { local(assets); online(assets) } catch(error:Throwable) { failure=error }
                finally { Gdx.app.exit() }
            }
            override fun dispose() { assets.dispose() }
        },Lwjgl3ApplicationConfiguration().apply {
            setTitle("Cursed Grid editor controls smoke"); setWindowedMode(1600,900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("EDITOR_CONTROLS_UI_OK: local/fake-online; repeated exclusive rows; model placement side; command1call; no sticky press; disabled/pending/disconnect; card contrast; FullHD/2x")
    }
}
