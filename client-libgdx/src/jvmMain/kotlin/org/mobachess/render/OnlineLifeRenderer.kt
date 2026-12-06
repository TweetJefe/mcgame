package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.*
import org.mobachess.presentation.animation.*
import kotlin.math.*

/** Декорации подтверждённого снимка и жизненные циклы по событиям сервера. */
class OnlineLifeRenderer(private val assets: GameAssets) {
    private val sheets = mutableMapOf<String, List<TextureRegion>>()
    private val blender = SpriteFrameBlender()
    private val pull = SupernovaPullRenderer(assets)
    private val shuffle = SupernovaShuffleRenderer(assets)
    private val phoenix = PhoenixCaptureRenderer(assets)
    private fun frames(path: String) = sheets.getOrPut(path) {
        val texture = assets.texture(path)
        TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }
    }
    private fun pos(square: OnlineSquare) = Position(square.row, square.column)
    private fun sprite(batch: SpriteBatch, path: String, progress: Float, at: Point, size: Float, opacity: Float = 1f) {
        val frames = frames(path); val frame = progress.coerceIn(0f, 1f) * 15f
        val index = frame.toInt().coerceIn(0, 15)
        batch.setColor(1f, 1f, 1f, opacity.coerceIn(0f, 1f))
        blender.draw(batch, frames[index], frames[(index + 1).coerceAtMost(15)], frame - index) {
            batch.draw(frames[index], at.x - size / 2, at.y, size, size)
        }
    }
    private fun stationary(batch: SpriteBatch, geometry: BoardGeometry, square: OnlineSquare,
                           path: String, progress: Float, size: Float, height: Float, opacity: Float = 1f) {
        val bounds = BoardEffectLayout.stationary(geometry, Position(square.row, square.column), size, height)
        sprite(batch, path, progress, bounds.bottom, bounds.size, opacity)
    }
    fun ground(batch: SpriteBatch, geometry: BoardGeometry, state: ClientGameState, timeline: OnlineAbilityTimeline) {
        timeline.terrainActive.forEach { effect ->
            val center = (effect.destination ?: effect.origin)?.let(::pos) ?: return@forEach
            when(effect.ability) {
                "supernova.pull" -> pull.draw(batch, geometry, center,
                    effect.event.effectAttributes["radius"]?.toIntOrNull()?.coerceIn(1,8) ?: 3, effect.age)
                "supernova.shuffle" -> shuffle.draw(batch, geometry, center,
                    effect.event.effectAttributes["radius"]?.toIntOrNull()?.coerceIn(1,8) ?: 2, effect.age)
            }
        }
        state.life.vines.forEach { vine ->
            val effect = timeline.terrainActive.lastOrNull { it.ability == "leshy.planted" && it.event.actorId == vine.sourceId && it.event.turnNumber.toLong() == vine.castTurn }
            vine.cells.forEachIndexed { index, square ->
                val growth = effect?.let { ((it.age - index * .14f) / 1.25f).coerceIn(0f, 1f) } ?: 1f
                stationary(batch, geometry, square, LeshyEffectRenderer.VINE_PATH, growth, 104f, 104f * .46f, .85f)
            }
        }
        batch.color = Color.WHITE
    }
    fun hidden(timeline: OnlineAbilityTimeline): Set<Int> = timeline.terrainActive.flatMap { effect ->
        when (effect.ability) {
            "legacy.yaga_birth" -> if (effect.age < .8f) listOfNotNull(effect.event.targetId) else emptyList()
            "legacy.yaga_mature", "phoenix.egg", "phoenix.hatch", "phoenix.return" -> listOfNotNull(effect.event.actorId)
            "supernova.pull", "supernova.shuffle" -> effect.subjects.map { it.id }
            else -> emptyList()
        }
    }.toSet()
    fun tree(batch: SpriteBatch, anchor: Point, opacity: Float = 1f, growth: Float = 1f, scale: Float = 1f) =
        sprite(batch, LeshyEffectRenderer.TREE_PATH, growth, Point(anchor.x, anchor.y - 5f * scale), 125f*scale, opacity)
    fun effects(batch: SpriteBatch, geometry: BoardGeometry, state: ClientGameState, timeline: OnlineAbilityTimeline, pieces: OnlineAbilityRenderer) {
        timeline.terrainActive.forEach { effect ->
            val progress = (effect.age / effect.duration).coerceIn(0f, 1f)
            val at = (effect.destination ?: effect.origin)?.let { geometry.anchor(pos(it)) } ?: return@forEach
            when (effect.ability) {
                "legacy.yaga_birth", "legacy.yaga_mature", "phoenix.egg", "phoenix.hatch" -> {
                    if (effect.ability != "legacy.yaga_birth") {
                        val model = if (progress < .5f) effect.priorActor else effect.actor
                        model?.let { pieces.piece(batch, geometry, it) }
                    }
                    val path = when (effect.ability) {
                        "phoenix.egg" -> PhoenixEggEffectFactory.PATH
                        "phoenix.hatch" -> PhoenixHatchEffectFactory.PATH
                        else -> IzbaSummonEffectFactory.PATH
                    }
                    val square = effect.destination ?: effect.origin ?: return@forEach
                    val size = when(effect.ability) { "phoenix.egg" -> 150f; "phoenix.hatch" -> 170f; else -> 140f }
                    val height = if(effect.ability.startsWith("phoenix.")) 66f else 62f
                    stationary(batch, geometry, square, path, progress, size, height,
                        minOf(effect.age / .08f, (effect.duration - effect.age) / .16f, 1f))
                }
                "leshy.expired" -> effect.cells.forEach { stationary(batch, geometry, it, LeshyEffectRenderer.VINE_PATH, 1f - progress, 104f, 104f * .46f, 1f - progress) }
                "phoenix.return" -> {
                    val from = effect.destination ?: return@forEach
                    val to = effect.origin ?: return@forEach
                    val pose = phoenix.pose(pos(from),pos(to),effect.age,geometry)
                    if (effect.age < .55f) effect.subjects.forEach { pieces.piece(batch, geometry, it) }
                    effect.actor?.let { pieces.pose(batch, geometry, it, pose) }
                    phoenix.draw(batch, geometry, pos(from), pos(to), effect.age)
                }
                "supernova.pull", "supernova.shuffle" -> {
                    val placements = OnlineLifeEvents.placements(effect.event)
                    val raw = if(effect.ability == "supernova.pull") ((effect.age - .3f) / 1f).coerceIn(0f,1f)
                        else ((effect.age - .2f) / 1.9f).coerceIn(0f,1f)
                    val t = raw * raw * raw * (raw * (raw * 6f - 15f) + 10f)
                    placements.forEach { move ->
                        val model = effect.subjects.firstOrNull { it.id == move.id } ?: return@forEach
                        val from = geometry.display(pos(move.from)); val to = geometry.display(pos(move.to))
                        val center = geometry.display(pos(effect.destination ?: effect.origin ?: return@forEach))
                        var row = from.row + (to.row - from.row) * t
                        var column = from.column + (to.column - from.column) * t
                        if(effect.ability == "supernova.shuffle" && t > 0f && t < 1f) {
                            val ax = (from.column - center.column).toFloat(); val ay = (from.row - center.row).toFloat()
                            val bx = (to.column - center.column).toFloat(); val by = (to.row - center.row).toFloat()
                            val start = atan2(ay,ax); val end = atan2(by,bx); val tau = (2 * PI).toFloat()
                            val angle = start + (((end - start) % tau + tau) % tau + tau) * t
                            val radius = hypot(ax,ay) * (1f - t) + hypot(bx,by) * t
                            row = center.row + sin(angle) * radius; column = center.column + cos(angle) * radius
                        }
                        val point = when(t) { 0f -> geometry.anchor(pos(move.from)); 1f -> geometry.anchor(pos(move.to))
                            else -> geometry.point(column + .5f,row + .26f) }
                        val depth = BoardFigureLayout.depth(from.row + (to.row - from.row) * t)
                        pieces.piece(batch, geometry, model, anchor = point, depth = depth, ground = point)
                    }

                }
            }
        }
        state.pieces.filter { it.entangled || it.protected }.forEach { piece ->
            val at = geometry.anchor(pos(piece.position))
            if (piece.entangled) stationary(batch, geometry, piece.position, LeshyEffectRenderer.VINE_PATH, 1f, 104f, 104f * .46f, .7f)
            if (piece.protected) { batch.setColor(.95f, .8f, .2f, .9f); batch.draw(assets.pixel, at.x + 25f, at.y + 90f, 12f, 12f) }
        }
        batch.color = Color.WHITE
    }
    fun dispose() { blender.dispose(); pull.dispose(); shuffle.dispose(); phoenix.dispose() }
}