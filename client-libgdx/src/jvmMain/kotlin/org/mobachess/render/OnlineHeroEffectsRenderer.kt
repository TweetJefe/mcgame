package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.*

/** Сетевой адаптер существующего арта и примитивов. Конечные клетки берутся из снимков. */
class OnlineHeroEffectsRenderer(private val assets: GameAssets) {
    private val blender = SpriteFrameBlender()
    private val yarn = KikimoraYarnRenderer(assets)
    private val spear = SpriteProjectileRenderer(assets, "art/animations/ares/ares_skill1.png", AresSpearFlightFactory())
    private val grapple = ChronomlinGrappleRenderer(assets)
    private val lightning = LightningSpriteRenderer(assets)
    private val laser = DirectedBeamRenderer(assets, LumeshardAnimationArt.LASER_PATH, LumeshardLaserFactory())
    private val sheets = mutableMapOf<String, List<TextureRegion>>()
    private fun frames(path: String) = sheets.getOrPut(path) {
        val texture = assets.texture(path)
        TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }
    }
    private fun sprite(batch: SpriteBatch, path: String, progress: Float, x: Float, y: Float, size: Float, opacity: Float = 1f) {
        val frames = frames(path); val sample = SpriteFrameSample.interpolated(progress, frames.size)
        batch.setColor(1f, 1f, 1f, opacity.coerceIn(0f, 1f))
        blender.draw(batch, frames[sample.current], frames[sample.next], sample.blend) {
            batch.draw(frames[sample.current], x - size / 2, y - size / 2, size, size)
        }
    }
    fun draw(batch: SpriteBatch, geometry: BoardGeometry, playing: OnlineAbilityTimeline.Playing, pieces: OnlineAbilityRenderer) {
        fun pos(square: org.mobachess.match.state.OnlineSquare) = Position(square.row, square.column)
        val origin = geometry.anchor(pos(playing.actor)); val end = geometry.anchor(pos(playing.landing))
        val progress = (playing.age / playing.duration).coerceIn(0f, 1f)
        val endDepth = BoardEffectLayout.depth(geometry, pos(playing.landing))
        when (playing.ability) {
            "CHAIN_LIGHTNING", "THUNDERSTORM" -> playing.legs.forEachIndexed { index, leg ->
                val sky = playing.ability == "THUNDERSTORM"
                val beam = LightningBeam(if(sky) null else pos(leg.from), pos(leg.to), leg.targetId.toLong(),
                    if(sky) LightningPlane.SKY else LightningPlane.GROUND, 0f, .4f)
                lightning.draw(batch, geometry, beam, playing.age - index * .15f)
            }
            "GRAPPLE" -> {
                val plan = ChronomlinGrapplePlan(playing.target.id.toLong(), pos(playing.actor), pos(playing.aim), pos(playing.landing))
                val pose = plan.casterPose(playing.age, geometry)
                pieces.pose(batch, geometry, playing.target, pose)
                grapple.draw(batch, geometry, plan, playing.age)
            }
            "EVOLVE", "CLAY_POT" -> {
                val evolve = playing.ability == "EVOLVE"
                val reveal = if (evolve) 11f / 16 else 8f / 16
                val model = if (progress < reveal) playing.target else playing.resultingPiece ?: playing.target
                pieces.piece(batch, geometry, model)
                sprite(batch, if (evolve) ChronomlinForgeEffectFactory.PATH else KikimoraPotEffectFactory.PATH,
                    progress, end.x, end.y + (if(evolve) 80f else 78f) * endDepth, 160f * endDepth, ((playing.duration - playing.age) / .2f).coerceIn(0f, 1f))
            }
            "YARN" -> {
                playing.legs.forEachIndexed { index, leg ->
                    if(pieces.currentPiece(leg.targetId) == null || pieces.visibility(leg.targetId) <= 0f) return@forEachIndexed
                    yarn.drawFlight(batch, geometry, YarnLeg(pos(leg.from), pos(leg.to), leg.targetId.toLong(), index * YarnLeg.FLIGHT), playing.age)
                }
                yarnWraps(batch, geometry, playing, pieces, front = true)
            }

            "TELEPORT" -> {
                val animation = LumeshardTeleportAnimation(PortalJourney(playing.target.id.toLong(), pos(playing.actor), pos(playing.landing)))
                val pose = animation.pose(playing.age, geometry)
                pieces.pose(batch, geometry, playing.target, pose)
                val second = playing.age >= LumeshardAnimationArt.PORTAL_SECONDS
                val at = if (second) end else origin
                sprite(batch, LumeshardAnimationArt.PORTAL_PATH, (playing.age % LumeshardAnimationArt.PORTAL_SECONDS) / LumeshardAnimationArt.PORTAL_SECONDS, at.x, at.y + 36f * pose.depth, 184f * pose.depth)
            }
            "LASER" -> laser.draw(batch, geometry, DirectedBeam(pos(playing.actor),pos(playing.landing),playing.duration),playing.age)
            "BOUNTY" -> sprite(batch, CrowAnimationArt.SKILL_PATH, progress, end.x, end.y + 76f * endDepth, 156f * endDepth)
            "STEAL" -> {
                val animation = CrowUltimateAnimation(); val pose = animation.pose(playing.age, 1600f, 900f)
                sprite(batch, CrowAnimationArt.ULTIMATE_PATH, progress, pose.x, pose.y, pose.size, pose.opacity)
            }
            "ARES_REVENGE" -> sprite(batch, AresRevengeEffectFactory.PATH, progress, end.x, end.y + 60f * endDepth, 128f * endDepth, .85f)
            "SPEAR" -> {
                spear.draw(batch, geometry, SpriteFlight(pos(playing.actor),pos(playing.landing),playing.duration), playing.age)
                if (playing.animatedPiece) {
                    val plan = SpearPlan(pos(playing.actor), pos(playing.landing), playing.target.id.toLong(), pos(playing.target.position), pos(playing.landing))
                    val pose = SpearCarryAnimation(plan, playing.target.id.toLong(), pos(playing.target.position), pos(playing.landing)).pose(playing.age, geometry)
                    pieces.pose(batch, geometry, playing.target, pose)
                }
            }
        }
    }
    fun yarnWraps(batch: SpriteBatch, geometry: BoardGeometry, playing: OnlineAbilityTimeline.Playing,
                  pieces: OnlineAbilityRenderer, front: Boolean) {
        playing.legs.forEachIndexed { index, leg ->
            val piece = pieces.currentPiece(leg.targetId) ?: return@forEachIndexed
            if(!piece.stunned || pieces.visibility(piece.id) <= 0f) return@forEachIndexed
            val region = pieces.modelRegion(piece) ?: return@forEachIndexed
            val color = if(piece.side == org.mobachess.match.state.OnlineSide.WHITE) model.FigureColor.WHITE else model.FigureColor.BLACK
            yarn.drawWrap(batch, geometry, YarnLeg(Position(leg.from.row,leg.from.column),Position(leg.to.row,leg.to.column),leg.targetId.toLong(),index * YarnLeg.FLIGHT),
                playing.age, region, Position(piece.position.row,piece.position.column), assets.boardHeightRatio(piece.body,color), front)
        }
    }
    fun dispose() { blender.dispose(); laser.dispose(); yarn.dispose() }
}
