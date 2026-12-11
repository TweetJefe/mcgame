package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.utils.JsonReader
import model.Position
import org.junit.Assert.*
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.ClownBoxEffectFactory
import org.mobachess.render.BoardGeometry
import org.mobachess.render.OnlineAbilityRenderer
import org.mobachess.screen.OnlineMatchScreen
import org.mobachess.screen.ScreenNavigation
import org.mobachess.session.GameSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.*

/** Real GL screen and real mouse input; deterministic confirmed server snapshots. */
object BoxMovementUiSmoke {
    @JvmStatic fun main(args: Array<String>) {
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            override fun create() { assets = GameAssets() }
            override fun render() {
                try {
                    for (sandbox in listOf(false, true)) for (side in listOf("WHITE", "BLACK")) checkFlow(side, sandbox)
                } catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            private fun checkFlow(side: String, sandbox: Boolean) {
                var incoming: ((GameServerMessage) -> Unit)? = null
                val sent = mutableListOf<String>()
                val transport = object : OnlineGameTransport {
                    override fun connect(url: String, onOpen: () -> Unit) = onOpen()
                    override fun send(message: String) { sent.add(message) }
                    override fun close() {}
                    override fun close(finalMessage: String?) {}
                }
                val session = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, _ ->
                    incoming = message; transport
                }, sandbox = sandbox)
                val navigation = object : ScreenNavigation {
                    override fun menu() {}; override fun heroes() {}; override fun localMatch() {}
                    override fun sandbox() {}; override fun match(session: GameSession) {}
                }
                val firstTurn = if (side == "WHITE") 1 else 2
                fun cast(id: Int, turn: Int, row: Int, col: Int) = """{"id":$id,"kind":"ABILITY_USED","turn_number":$turn,"actor_id":5,"target_id":3,"ability_id":"BOX","from_position":{"row":2,"column":2},"to_position":{"row":$row,"column":$col}}"""
                val box = cast(1, firstTurn, 3, 3)
                fun movement(id: Int, turn: Int, fr: Int, fc: Int, tr: Int, tc: Int) = """{"id":$id,"kind":"MOVE","turn_number":$turn,"actor_id":3,"from_position":{"row":$fr,"column":$fc},"to_position":{"row":$tr,"column":$tc}}"""
                fun snapshot(row: Int, col: Int, boxed: Boolean, used: Boolean, events: String,
                             turn: Int = firstTurn, ready: Boolean = !boxed && !used,
                             expires: Int = firstTurn + 2) = """{
                    "phase":"ACTIVE","viewer_side":"$side","active_side":"$side","turn_number":$turn,"move_used":$used,
                    "sandbox":{"enabled":true,"unlimited":true,"catalog":[{"body":"PAWN","title":"Пешка"}]},
                    "pieces":[{"id":1,"side":"WHITE","body":"KING","position":{"row":0,"column":0}},
                    {"id":2,"side":"BLACK","body":"KING","position":{"row":7,"column":7}},
                    {"id":3,"side":"$side","body":"PAWN","position":{"row":$row,"column":$col},"boxed":$boxed,"boxed_through_turn":${if (boxed) expires else 0},"move_available":$ready},
                    {"id":5,"side":"$side","body":"KNIGHT","hero_id":"CLOWNGANGER","position":{"row":2,"column":2}}],
                    "events":[$events],"clock":{"white_ns":99000000000,"black_ns":99000000000},"outcome":{"finished":false}}
                """
                fun emit(type: String, payload: String, version: Long? = 1, request: String? = null) {
                    incoming!!(GameProtocol.decode("""{"protocol_version":1,"type":"$type","request_id":${request?.let { "\"$it\"" } ?: "null"},"match_id":"box-ui","state_version":$version,"payload":$payload}"""))
                }
                session.connect(); emit("Authenticated", "{}", null)
                emit("Snapshot", snapshot(3,3,false,false,""))
                val ui = OnlineMatchScreen(assets, navigation, session)
                val geometry = BoardGeometry().apply { flipped = side == "BLACK" && !sandbox }
                fun point(row: Int, col: Int): Pair<Int, Int> {
                    val at = geometry.anchor(Position(row,col))
                    val screen = ui.viewport.project(Vector2(at.x,at.y))
                    return screen.x.toInt() to (900-screen.y.toInt())
                }
                fun press(row: Int, col: Int) { val (x,y) = point(row,col); Gdx.input.inputProcessor.touchDown(x,y,0,Input.Buttons.LEFT) }
                fun release(row: Int, col: Int) { val (x,y) = point(row,col); Gdx.input.inputProcessor.touchUp(x,y,0,Input.Buttons.LEFT) }
                fun targets(row: Int, col: Int) {
                    val query = sent.map { JsonReader().parse(it) }.last { it.getString("type") == "GetTargets" }
                    emit("Targets", """{"piece_id":3,"targets":[{"row":$row,"column":$col}]}""", session.state!!.version, query.getString("request_id"))
                }
                val prefix = (if(sandbox) "sandbox" else "match") + "-" + side.lowercase()
                try {
                    ui.resize(1600,900); ui.show(); ui.render(0f)
                    emit("Snapshot", snapshot(3,3,true,false,box), 2)
                    assertTrue(session.visuals.terrainActive.any { it.ability == "BOX" })
                    capture("$prefix-before-input")
                    assertFalse(session.state!!.pieces.first { it.id == 3 }.moveAvailable)
                    emit("Snapshot", snapshot(3,3,true,true,box, firstTurn + 2, ready = true), 3)
                    ui.render(0f)
                    press(3,3); release(3,3)
                    assertEquals("selection: connected=${session.connected}, screen=${Gdx.graphics.width}x${Gdx.graphics.height}, point=${point(3,3)}, sent=$sent", 3, session.selectedPiece)
                    targets(3,4); ui.render(0f)
                    assertTrue(session.visuals.terrainActive.none { it.ability == "BOX" })
                    capture("$prefix-selected")
                    press(3,4); release(3,4)
                    assertEquals("MovePiece", JsonReader().parse(sent.last()).getString("type"))
                    val firstMove = movement(2,firstTurn + 2,3,3,3,4)
                    emit("Snapshot", snapshot(3,4,true,true,"$box,$firstMove", firstTurn + 2), 4)
                    ui.render(.18f)
                    assertTrue(session.movements.active.single().piece.boxed)
                    capture("$prefix-click-moving")
                    ui.render(1f)
                    val secondCast = cast(3, firstTurn + 6, 3, 4)
                    val history = "$box,$firstMove,$secondCast"
                    emit("Snapshot", snapshot(3,4,true,false,history, firstTurn + 6, expires = firstTurn + 8), 5)
                    emit("Snapshot", snapshot(3,4,true,false,history, firstTurn + 8, ready = true, expires = firstTurn + 8), 6)
                    ui.render(0f)
                    val renderer = OnlineAbilityRenderer(assets)
                    try { assertSame(assets.uiSprite(ClownBoxEffectFactory.MODEL_PATH).texture,
                        renderer.modelRegion(session.state!!.pieces.first { it.id==3 })!!.texture) }
                    finally { renderer.dispose() }
                    press(3,4); targets(4,4)
                    val (x,y) = point(4,4)
                    Gdx.input.inputProcessor.touchDragged(x,y,0)
                    repeat(5) { ui.render(.04f) }
                    capture("$prefix-drag-held")
                    release(4,4)
                    assertEquals("MovePiece", JsonReader().parse(sent.last()).getString("type"))
                    val payload = JsonReader().parse(sent.last()).get("payload")
                    assertEquals(4,payload.get("destination").getInt("row"))
                    assertEquals(4,payload.get("destination").getInt("column"))
                    emit("Snapshot", snapshot(4,4,true,false,"$history,${movement(4,firstTurn + 8,3,4,4,4)}",
                        firstTurn + 8, expires = firstTurn + 8), 7)
                    ui.render(.02f); ui.render(.18f)
                    assertTrue(session.movements.active.single().piece.boxed)
                    capture("$prefix-drag-moving")
                    ui.render(1f)
                    assertTrue(session.movements.active.isEmpty())
                    capture("$prefix-arrived")
                } finally { ui.dispose() }
            }
            private fun capture(name: String) {
                val pixmap = Pixmap.createFromFrameBuffer(0,0,1600,900)
                try { PixmapIO.writePNG(Gdx.files.absolute("build/reports/box-movement-ui/$name.png"), pixmap,6,true) }
                finally { pixmap.dispose() }
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply {
            setTitle("Box movement smoke"); setWindowedMode(1600,900); setInitialVisible(false)
            setPauseWhenLostFocus(false); setPauseWhenMinimized(false); disableAudio(true)
        })
        failure?.let { throw it }
        println("BOX_MOVEMENT_UI_OK: clicks and drags for both sides in match and sandbox")
    }
}
