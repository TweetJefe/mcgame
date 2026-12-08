package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.OnlineMine
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSquare
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import org.mobachess.presentation.animation.FaunCloudArt
import org.mobachess.presentation.animation.FaunInvisibilityVisuals
import org.mobachess.presentation.animation.BolotnikAmbushFactory
import org.mobachess.presentation.animation.MoleminerMineArt
import org.mobachess.presentation.animation.MoleminerUltimateArt
import org.mobachess.presentation.animation.SpriteFrameSample
import kotlin.math.PI
import kotlin.math.sin

/** Рисует только полученную проекцию и фактические серверные события. */
class OnlineTerrainRenderer(private val assets: GameAssets) {
    private val sheets = mutableMapOf<String, List<TextureRegion>>()
    private val blender = SpriteFrameBlender()
    private val bolotnik = BolotnikProjectileRenderer(assets)
    private val faun = FaunCloudRenderer(assets)
    private val moleminer = MoleminerUltimateRenderer(assets)
    private val vertices = FloatArray(20)
    private var elapsed = 0f
    private var bombTexture: com.badlogic.gdx.graphics.Texture? = null
    private val bomb by lazy {
        val image = com.badlogic.gdx.graphics.Pixmap(com.badlogic.gdx.Gdx.files.internal(MoleminerMineArt.BOMB_PATH))
        image.setBlending(com.badlogic.gdx.graphics.Pixmap.Blending.None)
        var left = image.width; var top = image.height; var right = -1; var bottom = -1
        for (y in 0 until image.height) for (x in 0 until image.width) {
            if (image.getPixel(x, y) ushr 8 == 0xFFFFFF) image.drawPixel(x, y, 0)
            if ((image.getPixel(x, y) and 255) > 24) {
                left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y)
            }
        }
        val texture = com.badlogic.gdx.graphics.Texture(image)
        texture.setFilter(com.badlogic.gdx.graphics.Texture.TextureFilter.Linear, com.badlogic.gdx.graphics.Texture.TextureFilter.Linear)
        bombTexture = texture; image.dispose()
        if (right >= left) TextureRegion(texture, left, top, right - left + 1, bottom - top + 1) else TextureRegion(texture)
    }
    private fun frames(path: String) = sheets.getOrPut(path) {
        val texture = assets.texture(path)
        TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }
    }
    private fun position(square: OnlineSquare) = Position(square.row, square.column)
    private fun project(batch: SpriteBatch, geometry: BoardGeometry, square: OnlineSquare, region: TextureRegion, opacity: Float) {
        val corners = geometry.corners(position(square))
        val color = Color.toFloatBits(1f, 1f, 1f, opacity)
        intArrayOf(0, 3, 2, 1).forEachIndexed { index, corner ->
            val p = corners[corner]; val offset = index * 5
            vertices[offset] = p.x; vertices[offset + 1] = p.y; vertices[offset + 2] = color
            vertices[offset + 3] = if (index < 2) region.u else region.u2
            vertices[offset + 4] = if (index == 0 || index == 3) region.v2 else region.v
        }
        batch.draw(region.texture, vertices, 0, vertices.size)
    }
    fun update(delta: Float) { elapsed += delta.coerceAtLeast(0f) }
    fun ground(batch: SpriteBatch, geometry: BoardGeometry, state: ClientGameState, timeline: OnlineAbilityTimeline) {
        state.terrain.clouds.forEach { cloud ->
            val cast = timeline.terrainActive.lastOrNull { it.ability == "CLOUD" && it.event.actorId == cloud.casterId && it.event.turnNumber.toLong() == cloud.castTurn }
            val growth = cast?.let { ((it.age - FaunCloudArt.CLOUD_START) / FaunCloudArt.GROW_SECONDS).coerceIn(0f, 1f) } ?: 1f
            val index = if (growth < 1f) 3 + (growth * 4).toInt().coerceIn(0, 3) else 8 + ((elapsed / 1.2f % 1f) * 8).toInt()
            val frame = frames(FaunCloudArt.CLOUD_PATH)[index]
            cloud.cells.forEach { project(batch, geometry, it, frame, FaunCloudArt.OPACITY * growth) }
        }
        state.terrain.mud.forEach { mud ->
            val cast = timeline.terrainActive.lastOrNull { mud.square in it.cells && it.ability in setOf("MUD",org.mobachess.presentation.animation.BolotnikArt.VOLLEY) }
            val landing = if(cast?.volley != null) org.mobachess.presentation.animation.BolotnikArt.landing(cast.cells.indexOf(mud.square))
                else org.mobachess.presentation.animation.BolotnikArt.MUD_FLIGHT
            if(cast == null || cast.age >= landing + org.mobachess.presentation.animation.BolotnikArt.IMPACT)
                bolotnik.pool(batch,geometry,mud.square,elapsed)
        }
        batch.color = Color.WHITE
    }
    fun mines(batch: SpriteBatch, geometry: BoardGeometry, state: ClientGameState, opacity: (OnlineMine) -> Float = { 1f }) {
        state.terrain.mines.filter { mine -> state.pieces.none { it.position == mine.square } }.forEach { mine ->
            val point = geometry.anchor(position(mine.square)); val bomb = bomb
            val size = 68f * BoardEffectLayout.depth(geometry, position(mine.square)); val width = size * bomb.regionWidth / bomb.regionHeight
            val alpha = opacity(mine) * (if (mine.revealed) .55f else 1f)
            batch.setColor(1f, 1f, 1f, alpha)
            batch.draw(bomb, point.x - width / 2, point.y, width, size)
            batch.color = Color.WHITE
        }
    }
    private fun sprite(batch: SpriteBatch, path: String, progress: Float, x: Float, y: Float, size: Float, opacity: Float = 1f) {
        val frames = frames(path); val sample = SpriteFrameSample.interpolated(progress.coerceIn(0f, 1f), frames.size)
        batch.setColor(1f, 1f, 1f, opacity.coerceIn(0f, 1f))
        blender.draw(batch, frames[sample.current], frames[sample.next], sample.blend) {
            batch.draw(frames[sample.current], x - size / 2, y, size, size)
        }
    }
    fun effects(batch: SpriteBatch, geometry: BoardGeometry, timeline: OnlineAbilityTimeline, pieces: OnlineAbilityRenderer) {
        timeline.terrainActive.forEach { effect ->
            val progress = effect.age / effect.duration
            val origin = effect.origin?.let { geometry.anchor(position(it)) }
            val end = effect.destination?.let { geometry.anchor(position(it)) }
            val square = effect.destination ?: effect.origin ?: return@forEach
            val at = end ?: origin ?: return@forEach
            fun stationary(path: String, time: Float, size: Float, height: Float) {
                val bounds = BoardEffectLayout.stationary(geometry,position(square),size,height)
                sprite(batch,path,time,bounds.bottom.x,bounds.bottom.y,bounds.size)
            }
            when (effect.ability) {
                "CLOUD" -> if (origin != null && end != null) {
                    faun.drawBottle(batch, geometry, position(requireNotNull(effect.origin)),
                        position(requireNotNull(effect.destination)), effect.age)
                }
                "INVISIBILITY" -> stationary(FaunInvisibilityVisuals.PATH, progress, 160f, 72f)
                "PLANT_MINE" -> stationary(MoleminerMineArt.PLANT_PATH, progress, 96f, 46f)
                "MUD" -> {
                    val from = effect.origin
                    val target = effect.destination ?: effect.cells.firstOrNull()
                    if(from != null && target != null) {
                        bolotnik.flight(batch,geometry,from,target,effect.age,false)
                        bolotnik.impact(batch,geometry,target,effect.age-org.mobachess.presentation.animation.BolotnikArt.MUD_FLIGHT)
                    }
                }
                org.mobachess.presentation.animation.BolotnikArt.VOLLEY -> effect.volley?.let { volley ->
                    volley.destinations.forEachIndexed { index,target ->
                        bolotnik.flight(batch,geometry,volley.origin,target,effect.age-org.mobachess.presentation.animation.BolotnikArt.launch(index),true)
                        bolotnik.impact(batch,geometry,target,effect.age-org.mobachess.presentation.animation.BolotnikArt.landing(index))
                    }
                    bolotnik.volleyPieces(batch,geometry,effect,pieces)
                }
                "DETONATE" -> {
                    if(effect.age < MoleminerUltimateArt.TAKEOFF) effect.priorActor?.let { pieces.piece(batch,geometry,it) }
                    if(effect.origin != null && effect.destination != null)
                        moleminer.draw(batch,geometry,position(effect.origin),position(effect.destination),effect.age)
                }
                "MINE_TRIGGER", "BLAST_CAPTURE", "BLAST_DEATH" -> stationary(MoleminerUltimateArt.EXPLOSION_PATH, progress, 150f, 69f)
                "BOG_CAPTURE" -> {
                    stationary(BolotnikAmbushFactory.PATH, 1f - progress, 125f, 48f)
                    effect.actor?.takeIf { it.position == effect.destination }?.let { actor ->
                        val height = if (progress < .4f) -75f + 140f * (1f - (1f - progress / .4f) * (1f - progress / .4f))
                            else 65f * (1f - ((progress - .4f) / .6f).let { it * it * (3f - 2f * it) })
                        val depth = BoardEffectLayout.depth(geometry,position(square))
                        pieces.pose(batch, geometry, actor, org.mobachess.presentation.animation.PiecePose(
                            Point(at.x,at.y + height * depth),at,sin(progress * PI).toFloat() * -12f,depth,clipBelowGround = true))
                    }
                }
            }
        }
        batch.color = Color.WHITE
    }
    fun dispose() { bolotnik.dispose(); blender.dispose(); faun.dispose(); moleminer.dispose(); bombTexture?.dispose() }
}
