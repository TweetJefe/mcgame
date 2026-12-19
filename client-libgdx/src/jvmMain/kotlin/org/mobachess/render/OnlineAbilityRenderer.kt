package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Matrix4
import game.heroes.HeroType
import model.FigureColor
import model.Position
import org.mobachess.settings.ClientSettings
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.OnlinePiece
import org.mobachess.match.state.OnlineSide
import org.mobachess.presentation.animation.OnlineAbilityTimeline

/** Мост сетевого события к существующей траектории BoardSlideAnimation, без GameSnapshot. */
class OnlineAbilityRenderer(private val assets: GameAssets,
                            private val settings: ClientSettings? = null) {
    private val pieceTypeBadges = PieceTypeBadgeRenderer(assets)
    private val wanted = CrowWantedRenderer(assets)
    private val chargeBadges = LightningChargeBadgeRenderer(assets)
    private var chargeIndicators: Map<Long, List<org.mobachess.presentation.LightningChargeIndicators.Stack>> = emptyMap()
    private val shadows = PieceShadowRenderer()
    private val clipping = PieceClipRenderer()
    private val outlines = PieceOutlineRenderer()
    private val final = OnlineFinalRenderer(assets)
    private val life = OnlineLifeRenderer(assets)
    private val heroes = OnlineHeroEffectsRenderer(assets)
    private val potModel by lazy { KikimoraPotRenderer(assets) }
    private var potUsed = false
    fun dispose() { clipping.dispose(); shadows.dispose(); statuses.dispose(); final.dispose(); life.dispose(); heroes.dispose(); if (potUsed) potModel.dispose() }
    var visibility: (Int) -> Float = { 1f }
    private val statuses = FigureStatusRenderer(assets)
    private var currentState: org.mobachess.match.state.ClientGameState? = null
    fun currentPiece(id: Int) = currentState?.pieces?.firstOrNull { it.id == id }
    private fun appearance(piece: OnlinePiece): OnlinePiece = currentState?.let {
        org.mobachess.presentation.OnlinePieceAppearance.displayed(it, piece)
    } ?: piece

    fun modelRegion(piece: OnlinePiece): com.badlogic.gdx.graphics.g2d.TextureRegion? {
        val model = appearance(piece)
        if (piece.boxed) return assets.uiSprite(org.mobachess.presentation.animation.ClownBoxEffectFactory.MODEL_PATH)
        val hero = model.heroId?.let { id -> HeroType.entries.firstOrNull { it.name == id } }
        val color = if(model.side == OnlineSide.WHITE) FigureColor.WHITE else FigureColor.BLACK
        return assets.sprite(hero ?: HeroType.NONE, model.body, color, model.pocketWarrior)
    }
    fun yarnWraps(batch: SpriteBatch, geometry: BoardGeometry, timeline: OnlineAbilityTimeline, front: Boolean) {
        timeline.active.filter { it.ability == "YARN" }.forEach { heroes.yarnWraps(batch, geometry, it, this, front) }
    }
    fun updateStatuses(state: org.mobachess.match.state.ClientGameState?, delta: Float, suppressReadiness: Set<Int> = emptySet()) {
        currentState = state
        chargeIndicators = state?.let(org.mobachess.presentation.LightningChargeIndicators::online).orEmpty()
        wanted.update(delta)
        if (state == null) return
        statuses.update(state.matchId, state.pieces.associate { piece ->
            piece.id.toLong() to org.mobachess.presentation.animation.FigureStatusAnimation.active(piece.stunned,piece.blindTurns > 0,piece.silenced,piece.magicImmune,
                piece.ultimateReady && piece.id !in suppressReadiness)
        }, delta)
    }
    private val hookRenderer = EbisuHookRenderer(assets)
    fun piece(batch: SpriteBatch, geometry: BoardGeometry, piece: OnlinePiece, selected: Boolean = false,
              anchor: Point = geometry.anchor(Position(piece.position.row, piece.position.column)), scale: Float = 1f, opacity: Float = 1f, treeGrowth: Float = 1f,
              depth: Float = BoardFigureLayout.depth(geometry.display(Position(piece.position.row,piece.position.column)).row.toFloat()),
              ground: Point = anchor, rotation: Float = 0f) {
        val bounds = drawModel(batch, geometry, appearance(piece), selected, anchor, scale, opacity, treeGrowth, depth, ground, rotation)
        if (bounds != null && currentState?.economy?.marks?.any { it.targetId == piece.id } == true) {
            wanted.draw(batch, bounds, depth * scale, opacity * visibility(piece.id))
        }
        bounds?.let {
            chargeBadges.draw(batch, it.x, it.y, it.width, it.height, depth * scale, opacity * visibility(piece.id),
                chargeIndicators[piece.id.toLong()].orEmpty())
        }
    }

    private fun drawModel(batch: SpriteBatch, geometry: BoardGeometry, piece: OnlinePiece, selected: Boolean,
                          anchor: Point, scale: Float, opacity: Float, treeGrowth: Float,
                          depth: Float, ground: Point, rotation: Float): CrowWantedRenderer.ModelBounds? {
        val visibleOpacity = opacity * visibility(piece.id)
        if (visibleOpacity <= 0f) return null
        val modelScale = depth*scale
        if(piece.body != "PAWN") shadows.draw(batch,ground,85f*modelScale,modelScale,visibleOpacity)
        if (piece.ward || piece.body == "WARD") {
            final.lotus(batch, anchor, visibleOpacity, modelScale)
            statuses.draw(batch,piece.id.toLong(),null,anchor.x-50f*modelScale,anchor.y,100f*modelScale,90f*modelScale,modelScale,visibleOpacity,face=false)
            return CrowWantedRenderer.ModelBounds(anchor.x-50f*modelScale,anchor.y,100f*modelScale,90f*modelScale)
        }
        if (piece.boxed) {
            val region = assets.uiSprite(org.mobachess.presentation.animation.ClownBoxEffectFactory.MODEL_PATH)
            val size = BoardFigureLayout.fit(region.regionWidth,region.regionHeight,modelScale,
                assets.boardHeightRatio(piece.body,if(piece.side==OnlineSide.WHITE) FigureColor.WHITE else FigureColor.BLACK))
            val height = size.height; val width = size.width
            val previousTransform = if (rotation != 0f) Matrix4(batch.transformMatrix) else null
            if (previousTransform != null) batch.transformMatrix = Matrix4(previousTransform)
                .translate(anchor.x, anchor.y, 0f).rotate(0f, 0f, 1f, rotation).translate(-anchor.x, -anchor.y, 0f)
            try {
                batch.setColor(1f, 1f, 1f, visibleOpacity)
                batch.draw(region, anchor.x-width/2, anchor.y, width, height)
                statuses.draw(batch,piece.id.toLong(),null,anchor.x-width/2,anchor.y,width,height,modelScale,visibleOpacity,face=false)
            } finally {
                if (previousTransform != null) batch.transformMatrix = previousTransform
                batch.color = Color.WHITE
            }
            return CrowWantedRenderer.ModelBounds(anchor.x-width/2f,anchor.y,width,height)
        }
        if (piece.tree) {
            life.tree(batch, anchor, visibleOpacity, treeGrowth, modelScale)
            statuses.draw(batch,piece.id.toLong(),null,anchor.x-48f*modelScale,anchor.y,96f*modelScale,120f*modelScale,modelScale,visibleOpacity,face=false)
            return CrowWantedRenderer.ModelBounds(anchor.x-48f*modelScale,anchor.y,96f*modelScale,120f*modelScale)
        }
        if (piece.potted) {
            potUsed = true; potModel.drawModel(batch, anchor, depth, scale, visibleOpacity)
            statuses.draw(batch,piece.id.toLong(),null,anchor.x-40f*modelScale,anchor.y,80f*modelScale,80f*modelScale,modelScale,visibleOpacity,face=false)
            return CrowWantedRenderer.ModelBounds(anchor.x-40f*modelScale,anchor.y,80f*modelScale,80f*modelScale)
        }
        val hero = piece.heroId?.let { id -> HeroType.entries.firstOrNull { it.name == id } }
        val color = if (piece.side == OnlineSide.WHITE) FigureColor.WHITE else FigureColor.BLACK
        val form = org.mobachess.assets.HeroFormArtCatalog.pathFor(hero ?: HeroType.NONE, piece.body, color)
        val region = modelRegion(piece) ?: return null
        val size = BoardFigureLayout.fit(region.regionWidth,region.regionHeight,modelScale,
            assets.boardHeightRatio(piece.body,color))
        val width = size.width; val height = size.height
        val x = anchor.x-width*assets.spriteAnchorX(region)
        val previousTransform = if(rotation!=0f) Matrix4(batch.transformMatrix) else null
        if(previousTransform!=null) batch.transformMatrix = Matrix4(previousTransform).translate(anchor.x,anchor.y,0f)
            .rotate(0f,0f,1f,rotation).translate(-anchor.x,-anchor.y,0f)
        try {
            if (hero == null || hero == HeroType.NONE) {
                outlines.draw(batch,region,x,anchor.y,width,height,1.25f*modelScale,visibleOpacity)
            }
            batch.setColor(1f,1f,1f,visibleOpacity)
            batch.draw(region,x,anchor.y,width,height)
            statuses.draw(batch,piece.id.toLong(),if (form == null) piece.heroId else null,
                x,anchor.y,width,height,modelScale,visibleOpacity,face = piece.body != "EGG", readinessHeroId = piece.heroId)
            if (hero != null && hero != HeroType.NONE && settings?.showPieceType != false) {
                pieceTypeBadges.draw(batch, piece.body, color, anchor, modelScale, visibleOpacity)
            }
        } finally {
            if(previousTransform!=null) batch.transformMatrix = previousTransform
            batch.color = Color.WHITE
        }
        return CrowWantedRenderer.ModelBounds(x,anchor.y,width,height)
    }
    fun pose(batch: SpriteBatch, geometry: BoardGeometry, piece: OnlinePiece,
             pose: org.mobachess.presentation.animation.PiecePose) {
        clipping.draw(batch, pose.clipBelowGround, pose.ground.y) {
            piece(batch, geometry, piece, anchor = pose.anchor, depth = pose.depth, ground = pose.ground,
                rotation = pose.rotation, scale = pose.sizeScale, opacity = pose.opacity * if(piece.invisible) .55f else 1f)
        }
    }
    fun draw(batch: SpriteBatch, geometry: BoardGeometry, timeline: OnlineAbilityTimeline) {
        timeline.active.forEach { playing ->
            if (playing.age < 0f) return@forEach
            if (playing.ability == org.mobachess.presentation.animation.EbisuLuckAnimation.ABILITY) return@forEach
            if (playing.ability !in setOf("HOOK", "SWALLOW")) { heroes.draw(batch, geometry, playing, this); return@forEach }
            val actor = geometry.anchor(Position(playing.actor.row, playing.actor.column))
            val origin = geometry.anchor(Position(playing.target.position.row, playing.target.position.column))
            val progress = (playing.age / playing.duration).coerceIn(0f, 1f)
            if (playing.hook) {
                val pose = playing.hookPlan.targetPose(playing.age, geometry)
                pose(batch, geometry, playing.target, pose)
                hookRenderer.draw(batch, geometry, playing.hookPlan, playing.age)
            } else {
                val anchor = Point(MathUtils.lerp(origin.x, actor.x, progress), MathUtils.lerp(origin.y, actor.y + 28f, progress))
                piece(batch, geometry, playing.target, anchor = anchor, scale = 1f - .85f * progress, opacity = 1f - progress)
            }
        }
        batch.color = Color.WHITE
    }
}
