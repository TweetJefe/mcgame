package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.*
import org.mobachess.presentation.animation.*

/** Отображает только разрешённую проекцию и опубликованную геометрию события. */
class OnlineFinalRenderer(private val assets: GameAssets) {
    private val sheets = mutableMapOf<String, List<TextureRegion>>()
    private val blender = SpriteFrameBlender()
    private val theft = GinsengTheftRenderer(assets)
    private val clownSplit = ClownSplitRenderer()
    private val illusionCloud = ClownIllusionHitRenderer(assets)
    private fun sprite(batch: SpriteBatch, path: String, progress: Float, at: Point, size: Float, opacity: Float = 1f) {
        val frames = sheets.getOrPut(path) { val t = assets.texture(path); TextureRegion.split(t, t.width / 4, t.height / 4).flatMap { it.toList() } }
        val frame = progress.coerceIn(0f, 1f) * 15f; val i = frame.toInt().coerceIn(0, 15)
        batch.setColor(1f, 1f, 1f, opacity.coerceIn(0f, 1f))
        blender.draw(batch, frames[i], frames[(i + 1).coerceAtMost(15)], frame - i) { batch.draw(frames[i], at.x - size / 2, at.y, size, size) }
    }
    private fun at(geometry: BoardGeometry, square: OnlineSquare) = geometry.anchor(Position(square.row, square.column))
    private fun stationary(batch: SpriteBatch, geometry: BoardGeometry, square: OnlineSquare,
                           path: String, progress: Float, size: Float, height: Float, opacity: Float = 1f) {
        val bounds = BoardEffectLayout.stationary(geometry, Position(square.row, square.column), size, height)
        sprite(batch, path, progress, bounds.bottom, bounds.size, opacity)
    }
    fun lotus(batch: SpriteBatch, anchor: Point, opacity: Float = 1f, scale: Float = 1f) = sprite(batch, ShivaLotusRenderer.PATH, 1f, Point(anchor.x, anchor.y - 14f*scale), 100f*scale, opacity)
    fun hidden(state: ClientGameState, timeline: OnlineAbilityTimeline): Set<Int> = timeline.terrainActive.flatMap { effect ->
        when (effect.ability) {
            ClownIllusionHitAnimation.EFFECT, OnlineClownSplit.EFFECT, "ILLUSION", "clown.deployed", "DISPLACE", "BOX", "strix.rewound", "sunwukong.shapeshift", "sunwukong.shift", "sunwukong.revert", "sunwukong.clone", "sunwukong.cloned" -> effect.resultingSubjects.map { it.id }
            "shiva.revived" -> if (effect.age < ShivaRebirthEffectFactory.REVEAL_SECONDS) state.final.births.filter { it.bornTurn == effect.event.turnNumber.toLong() && it.casterId == effect.event.actorId }.map { it.pieceId } else emptyList()
            else -> emptyList()
        }
    }.toSet()
    fun displayed(state: ClientGameState, piece: OnlinePiece): OnlinePiece {
        return org.mobachess.presentation.OnlinePieceAppearance.displayed(state,piece)
    }
    fun effects(batch: SpriteBatch, geometry: BoardGeometry, state: ClientGameState, timeline: OnlineAbilityTimeline, pieces: OnlineAbilityRenderer) {
        timeline.terrainActive.filter {
            it.ability == ClownIllusionHitAnimation.EFFECT || it.ability == OnlineClownSplit.EFFECT ||
                it.event.abilityId in OnlineFinalEvents.abilities || it.event.effectType in OnlineFinalEvents.effects
        }.forEach { effect ->
            val t = (effect.age / effect.duration).coerceIn(0f, 1f)
            val square = effect.destination ?: effect.origin ?: return@forEach
            val alpha = minOf(effect.age / .08f, (effect.duration - effect.age) / .16f, 1f)
            when (effect.ability) {
                ClownIllusionHitAnimation.EFFECT -> {
                    if (!OnlineClownIllusionHit.isCurrent(effect, state)) return@forEach
                    val from = effect.origin ?: return@forEach
                    val attacker = state.pieces.firstOrNull { it.id == effect.event.actorId } ?: return@forEach
                    val illusion = state.pieces.firstOrNull { it.id == effect.event.targetId } ?: return@forEach
                    val animation = ClownIllusionHitAnimation(attacker.id.toLong(), illusion.id.toLong(),
                        Position(from.row, from.column), Position(square.row, square.column))
                    if (animation.illusionOpacity(effect.age) > 0f) pieces.piece(batch, geometry, displayed(state, illusion),
                        opacity = if (illusion.invisible) .55f else 1f)
                    pieces.pose(batch, geometry, displayed(state, attacker), animation.attackerPose(effect.age, geometry))
                    illusionCloud.draw(batch, geometry, animation.square, effect.age, pieces.visibility(illusion.id))
                }
                "COPY_SPELL" -> {
                    val from = effect.destination ?: square; val to = effect.origin ?: square
                    theft.draw(batch, geometry, Position(from.row,from.column), Position(to.row,to.column),effect.age,effect.duration)
                }
                "DISPLACE", "strix.rewound" -> {
                    val previous = effect.subjects.firstOrNull()
                    val current = effect.resultingSubjects.firstOrNull()
                    val from = previous?.position ?: effect.origin ?: return@forEach
                    val to = effect.destination ?: return@forEach
                    if (current != null) {
                        if (effect.ability == "DISPLACE") {
                            val pose = GinsengDisplaceAnimation(current.id.toLong(), Position(from.row,from.column), Position(to.row,to.column)).pose(effect.age,geometry)
                            pieces.pose(batch,geometry,current,pose)
                        } else {
                            val animation = StrixRewindAnimation(StrixRewindVisualPlan(current.id.toLong(),Position(from.row,from.column),Position(to.row,to.column)))
                            animation.poses(effect.age,geometry).forEach { pose -> pieces.pose(batch,geometry,current,pose) }
                        }
                    }
                    if (effect.ability == "strix.rewound") {
                        stationary(batch, geometry, from, StrixRewindVisuals.PATH, t, 164f, 70f, alpha * .78f)
                        stationary(batch, geometry, to, StrixRewindVisuals.PATH, t, 164f, 70f, alpha * .78f)
                    }
                }
                "strix.timeSkip" -> {
                    val pose = StrixClockAnimation().pose(effect.age, 1600f, 900f)
                    val frames = sheets.getOrPut(StrixUltimateAnimationFactory.PATH) { val tx = assets.texture(StrixUltimateAnimationFactory.PATH); TextureRegion.split(tx, tx.width/4, tx.height/4).flatMap { it.toList() } }
                    val region = frames[StrixClockAnimation().frameIndex(effect.age, frames.size)]
                    batch.setColor(1f,1f,1f,alpha)
                    batch.draw(region, pose.x-pose.size/2, pose.y-pose.size/2, pose.size/2, pose.size/2, pose.size, pose.size, 1f, 1f, pose.rotation)
                }
                "shiva.revived" -> state.final.births.filter { it.bornTurn == effect.event.turnNumber.toLong() && it.casterId == effect.event.actorId }.forEach { birth ->
                    stationary(batch, geometry, birth.square, ShivaRebirthEffectFactory.PATH, t, 160f, 64f, alpha)
                }
                "shiva.dispelled" -> stationary(batch, geometry, square, ShivaLotusRenderer.PATH, t, 75f, 35f, alpha)
                "shiva.lotus", "shiva.planted", "shiva.expired" -> stationary(batch, geometry, square, ShivaLotusRenderer.PATH, if (effect.ability == "shiva.expired") 1f-t else t, 100f, 35f, alpha)
                "BOX" -> {
                    val model = if (t < ClownBoxEffectFactory.REVEAL_FRAME/15f) effect.subjects.firstOrNull() else effect.resultingSubjects.firstOrNull()
                    model?.let { pieces.piece(batch,geometry,it) }
                    stationary(batch, geometry, square, ClownBoxEffectFactory.PATH, t, 200f, 70f, alpha)
                }
                "ILLUSION", "clown.deployed", OnlineClownSplit.EFFECT -> {
                    val from = effect.origin ?: return@forEach
                    val origin = Position(from.row, from.column)
                    for (landing in effect.resultingSubjects) {
                        // Соперник видит две одинаковые модели из предыдущего снимка с общим временем полёта.
                        val model = if (effect.ability == OnlineClownSplit.EFFECT)
                            requireNotNull(effect.priorActor) else landing
                        val to = Position(landing.position.row, landing.position.column)
                        pieces.pose(batch, geometry, model, clownSplit.pose(origin, to, effect.age, geometry))
                    }
                }
                "sunwukong.shapeshift", "sunwukong.clone", "sunwukong.shift", "sunwukong.revert", "sunwukong.cloned" -> {
                    val model = if (t < WukongCloudEffectFactory.REVEAL_FRAME/15f) effect.subjects.firstOrNull() else effect.resultingSubjects.firstOrNull()
                    model?.let { pieces.piece(batch,geometry,it) }
                    stationary(batch, geometry, square, WukongCloudEffectFactory.PATH, t,
                        WukongCloudEffectFactory.SIZE, WukongCloudEffectFactory.HEIGHT_OFFSET, alpha)
                }
            }
        }
        batch.color = Color.WHITE
    }
    fun dispose() { illusionCloud.dispose(); blender.dispose() }
}
