package org.mobachess

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.utils.JsonReader
import game.draft.MatchDraft
import model.FigureColor
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.assets.HeroArtCatalog
import org.mobachess.presentation.HeroCatalog
import org.mobachess.screen.*
import org.mobachess.session.GameSession
import org.mobachess.session.LocalDraftSession
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.*
import java.util.concurrent.atomic.AtomicLong

/** Скрытая проверка реальных событий ЛКМ, локальной расстановки и серверных подтверждений. */
object PreparationUiSmoke {
    @JvmStatic fun main(args: Array<String>) {
        require(args.size == 1) { "Supply screenshot output directory" }
        var failure: Throwable? = null
        Lwjgl3Application(object : ApplicationAdapter() {
            private lateinit var assets: GameAssets
            override fun create() {
                assets = GameAssets(false)
                assets.manager.clear()
                val paths = mutableListOf(assets.backgroundPath, assets.matchBackgroundPath, assets.boardPath, DraftArtLayout.PATH)
                paths += HeroArtCatalog.paths
                for (side in listOf("white", "black")) for (body in listOf("pawn", "rook", "bishop", "knight", "king", "queen")) {
                    val name = if (side == "black" && body == "bishop") "blockbishop" else side + body
                    paths += "art/defualt-figures/$side/$name.png"
                }
                paths.distinct().forEach { assets.manager.load(it, Texture::class.java) }
                assets.manager.finishLoading()
                paths.distinct().forEach { assets.texture(it).setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear) }
            }
            override fun render() {
                try { local(); online("WHITE"); online("BLACK") }
                catch (error: Throwable) { failure = error }
                finally { Gdx.app.exit() }
            }
            private fun local() {
                val now = AtomicLong()
                val session = LocalDraftSession(now::get)
                repeat(16) { check(session.choose(session.available().first()) == MatchDraft.Result.SUCCESS) }
                var started = false
                val screen = DraftScreen(assets, navigation { started = true }, HeroCatalog(), session)
                screen.resize(1600, 900); screen.show(); draw(screen)
                val view = view(screen)
                val hero = session.snapshot().rosters().getValue(FigureColor.WHITE).first()
                val destination = session.placementTargets(FigureColor.WHITE, hero).first()
                capture("local-reserve")
                down(screen, source(screen, "placement-${hero.name}")); draw(screen)
                check(view.drag.heroId == hero.name)
                check(view.drag.targets == session.placementTargets(FigureColor.WHITE, hero).toSet())
                check(session.snapshot().assignments().isEmpty())
                move(screen, anchor(view, destination)); draw(screen); capture("local-held")
                up(screen, anchor(view, destination)); draw(screen)
                check(session.snapshot().assignments()[destination] == hero)
                capture("local-placed")

                val original = session.snapshot().assignments().toMap()
                down(screen, source(screen, "placement-${hero.name}")); draw(screen)
                move(screen, anchor(view, Position(3, 3))); up(screen, anchor(view, Position(3, 3))); draw(screen)
                check(session.snapshot().assignments() == original)
                val other = session.placementTargets(FigureColor.WHITE, hero).first { it != destination }
                down(screen, source(screen, "placement-${hero.name}")); draw(screen)
                move(screen, anchor(view, other)); up(screen, anchor(view, other)); draw(screen)
                check(session.snapshot().assignments()[other] == hero && destination !in session.snapshot().assignments())
                down(screen, source(screen, "placement-${hero.name}")); draw(screen)
                move(screen, Vector2(150f, 400f)); up(screen, Vector2(150f, 400f)); draw(screen)
                check(hero !in session.snapshot().assignments().values)

                click(screen, "side-BLACK"); draw(screen)
                check(view.geometry.flipped)
                val blackHero = session.snapshot().rosters().getValue(FigureColor.BLACK).first()
                val blackSquare = session.placementTargets(FigureColor.BLACK, blackHero).first()
                down(screen, source(screen, "placement-${blackHero.name}")); draw(screen)
                check(view.drag.targets.all { it.row >= 6 })
                move(screen, anchor(view, blackSquare)); up(screen, anchor(view, blackSquare)); draw(screen)
                check(session.snapshot().assignments()[blackSquare] == blackHero)
                capture("local-black")
                down(screen, source(screen, "placement-${blackHero.name}")); draw(screen)
                now.set(16_000_000_000L); draw(screen)
                check(started && session.snapshot().phase() == MatchDraft.Phase.COMPLETE && view.drag.heroId == null)
                val completed = session.snapshot().assignments().toMap()
                up(screen, anchor(view, blackSquare))
                check(session.snapshot().assignments() == completed)
                screen.hide(); screen.dispose()
            }
            private fun online(side: String) {
                lateinit var wire: Fake
                val session = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, _ -> Fake(message).also { wire = it } })
                session.connect(); wire.emit("Authenticated", match = null)
                wire.emit("MatchFound", payload = """{"side":"$side","rules_scope":"draft-v1","phase":"PREPARATION"}""")
                val enemy = if (side == "WHITE") "BLACK" else "WHITE"
                for (value in listOf(side, enemy)) wire.emit("DraftPresence", payload = """{"player_side":"$value","connected":true,"reconnect_remaining_ms":null}""")
                val target = if (side == "WHITE") Position(0, 0) else Position(7, 7)
                fun snapshot(version: Long, own: Boolean = false, enemyPlaced: Boolean = false, phase: String = "PREPARATION") {
                    val assignments = mutableListOf<String>()
                    if (own) assignments += """{"hero_id":"ZEUS","side":"$side","square":{"row":${target.row},"column":${target.column}}}"""
                    if (enemyPlaced) assignments += """{"hero_id":"PUDGE","side":"$enemy","square":{"row":${if(side=="WHITE")7 else 0},"column":${if(side=="WHITE")0 else 7}}}"""
                    wire.emit("DraftSnapshot", version, """{"phase":"$phase","step":16,"viewer_side":"$side","expected":null,
                        "catalog":[{"id":"ZEUS","display_name":"Zeus","role":"ROOK"},{"id":"PUDGE","display_name":"Ebisu","role":"ROOK"}],
                        "quotas":{"ROOK":1},"order":[],"bans":[],"rosters":{"$side":["ZEUS"],"$enemy":["PUDGE"]},"available_heroes":[],
                        "assignments":[${assignments.joinToString(",")}],"placement_targets":{"ZEUS":[{"row":${target.row},"column":${target.column}}]},
                        "clocks":{"action_ms":0,"reserve_ms":{"WHITE":0,"BLACK":0},"preparation_ms":15000},"actions":[]}""")
                }
                snapshot(10)
                val screen = OnlineDraftScreen(assets, navigation {}, session, connect = false)
                screen.resize(1600, 900); screen.show(); draw(screen)
                val view = view(screen)
                check(view.geometry.flipped == (side == "BLACK"))
                check(screen.stage.root.findActor<Actor>("online-placement-PUDGE") == null)
                down(screen, source(screen, "online-placement-ZEUS")); draw(screen)
                check(view.drag.targets == setOf(target))
                up(screen, anchor(view, Position(3, 3))); draw(screen)
                check(wire.commands("PlaceHero").isEmpty())
                down(screen, source(screen, "online-placement-ZEUS")); draw(screen)
                val hiddenBoard = enemyFrame()
                snapshot(11, enemyPlaced = true); draw(screen)
                check(session.draftState!!.assignments.none { it.side.name == enemy })
                check(enemyFrame().contentEquals(hiddenBoard)) { "Opponent placement changed the visible board" }
                check(view.drag.heroId == "ZEUS") { "Opponent placement cancelled own drag" }
                move(screen, anchor(view, target)); draw(screen); capture("online-${side.lowercase()}-held")
                check(wire.commands("PlaceHero").isEmpty())
                up(screen, anchor(view, target)); draw(screen)
                val command = wire.commands("PlaceHero").single()
                check(command.getLong("expected_version") == 11L)
                check(command.get("payload").get("square").getInt("row") == target.row)
                check(command.get("payload").get("square").getInt("column") == target.column)
                check(session.draftState!!.assignments.none { it.heroId == "ZEUS" })
                down(screen, source(screen, "online-placement-ZEUS")); up(screen, anchor(view, target)); draw(screen)
                check(wire.commands("PlaceHero").size == 1)
                snapshot(12, own = true, enemyPlaced = true); draw(screen)
                check(session.draftState!!.assignments.any { it.heroId == "ZEUS" })
                capture("online-${side.lowercase()}-placed")
                down(screen, source(screen, "online-placement-ZEUS")); draw(screen)
                move(screen, Vector2(150f, 400f)); up(screen, Vector2(150f, 400f)); draw(screen)
                check(wire.commands("ClearHeroPlacement").size == 1)
                snapshot(13, enemyPlaced = true); draw(screen)
                down(screen, source(screen, "online-placement-ZEUS")); draw(screen)
                wire.emit("DraftPresence", payload = """{"player_side":"$enemy","connected":false,"reconnect_remaining_ms":10000}""")
                draw(screen); check(view.drag.heroId == null)
                up(screen, anchor(view, target)); draw(screen)
                check(wire.commands("PlaceHero").size == 1)
                wire.emit("DraftPresence", payload = """{"player_side":"$enemy","connected":true,"reconnect_remaining_ms":null}""")
                draw(screen)
                down(screen, source(screen, "online-placement-ZEUS")); draw(screen)
                check(view.drag.heroId == "ZEUS")
                snapshot(14, enemyPlaced = true, phase = "COMPLETE"); draw(screen)
                check(view.drag.heroId == null)
                up(screen, anchor(view, target)); check(wire.commands("PlaceHero").size == 1)
                screen.hide(); screen.dispose()
            }
            private fun view(screen: SimpleScreen) = checkNotNull(screen.stage.root.findActor<PreparationBoardView>("preparation-board"))
            private fun source(screen: SimpleScreen, name: String): Vector2 {
                val actor = checkNotNull(screen.stage.root.findActor<Actor>(name)) { name }
                return actor.localToStageCoordinates(Vector2(actor.width / 2, actor.height / 2))
            }
            private fun anchor(view: PreparationBoardView, square: Position) = view.geometry.anchor(square).let { Vector2(it.x, it.y + 10f) }
            private fun input(screen: SimpleScreen, point: Vector2, kind: Int) {
                val p = screen.viewport.project(Vector2(point)); val x = p.x.toInt(); val y = Gdx.graphics.height - p.y.toInt()
                when (kind) {
                    0 -> Gdx.input.inputProcessor.touchDown(x, y, 0, Input.Buttons.LEFT)
                    1 -> Gdx.input.inputProcessor.touchDragged(x, y, 0)
                    2 -> Gdx.input.inputProcessor.touchUp(x, y, 0, Input.Buttons.LEFT)
                }
            }
            private fun down(screen: SimpleScreen, point: Vector2) = input(screen, point, 0)
            private fun move(screen: SimpleScreen, point: Vector2) = input(screen, point, 1)
            private fun up(screen: SimpleScreen, point: Vector2) = input(screen, point, 2)
            private fun click(screen: SimpleScreen, name: String) { val p = source(screen, name); down(screen, p); up(screen, p) }
            private fun draw(screen: SimpleScreen) = screen.render(1f / 60f)
            private fun enemyFrame(): ByteArray {
                val image = Pixmap.createFromFrameBuffer(420, 620, 760, 230)
                return try { ByteArray(image.width * image.height * 4).also { image.pixels.get(it) } }
                finally { image.dispose() }
            }
            private fun capture(name: String) {
                val pixmap = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
                PixmapIO.writePNG(Gdx.files.absolute(args[0]).child("$name.png"), pixmap, 6, true); pixmap.dispose()
            }
            override fun dispose() { assets.dispose() }
        }, Lwjgl3ApplicationConfiguration().apply { setWindowedMode(1600, 900); setInitialVisible(false) })
        failure?.let { throw it }
        println("PREPARATION_UI_OK: reserve, LMB drag, highlights, invalid drops, return, both sides, authoritative confirmation, pause and phase transition")
    }

    private fun navigation(onMatch: () -> Unit) = object : ScreenNavigation {
        override fun menu() {}
        override fun heroes() {}
        override fun localMatch() {}
        override fun sandbox() {}
        override fun match(session: GameSession) { onMatch() }
    }

    private class Fake(private val incoming: (GameServerMessage) -> Unit) : OnlineGameTransport {
        private val sent = mutableListOf<String>()
        override fun connect(url: String, onOpen: () -> Unit) = onOpen()
        override fun send(message: String) { sent += message }
        override fun close() {}
        override fun close(finalMessage: String?) { finalMessage?.let(::send) }
        fun commands(type: String) = sent.map { JsonReader().parse(it) }.filter { it.getString("type") == type }
        fun emit(type: String, version: Long? = null, payload: String = "{}", match: String? = "preparation-ui") {
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"$type","request_id":null,"match_id":${match?.let { "\"$it\"" } ?: "null"},"state_version":${version ?: "null"},"payload":$payload}"""))
        }
    }
}
