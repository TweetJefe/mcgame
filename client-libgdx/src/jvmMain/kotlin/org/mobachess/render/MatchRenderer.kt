package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Matrix4
import game.heroes.clownganger.ClownView
import game.heroes.leshy.LeshyMechanic
import game.heroes.shiva.ShivaMechanic
import game.state.GameSnapshot
import game.visibility.VisibilityRules
import model.FigureColor
import model.Position
import org.mobachess.settings.ClientSettings
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.MatchController
import org.mobachess.presentation.PieceDragState
import org.mobachess.presentation.CastFlashTimeline
import org.mobachess.presentation.animation.PieceAnimationTimeline
import org.mobachess.presentation.animation.StrixUltimateAnimationFactory
import org.mobachess.presentation.animation.StrixRewindVisuals
import org.mobachess.presentation.animation.StrixRewindVortexFactory
import org.mobachess.presentation.animation.PiecePose
import org.mobachess.presentation.animation.CrowAnimationArt
import org.mobachess.presentation.animation.CrowBountyEffectFactory
import org.mobachess.presentation.animation.CrowUltimateAnimationFactory
import org.mobachess.presentation.animation.LightningPlane
import org.mobachess.presentation.animation.LumeshardAnimationArt
import org.mobachess.presentation.animation.LumeshardLaserFactory
import org.mobachess.presentation.animation.LumeshardPortalFactory
import org.mobachess.presentation.animation.AresRevengeEffectFactory
import org.mobachess.presentation.animation.ChronomlinForgeEffectFactory

/** Отрисовка читает модель; игровые позиции не зависят от экранных координат спрайтов. */
class MatchRenderer(private val assets: GameAssets, val geometry: BoardGeometry,
                    private val settings: ClientSettings? = null) {
    private val pieceTypeBadges = PieceTypeBadgeRenderer(assets)
    private val coordinates = BoardCoordinatesRenderer(assets)
    private val kingHighlight = BoardCellHighlightRenderer(assets)
    private val statuses = FigureStatusRenderer(assets)
    private val wanted = CrowWantedRenderer(assets)
    private val chargeBadges = LightningChargeBadgeRenderer(assets)
    private val portraitRenderer = CircularPortraitRenderer()
    val hudLayout = HudLayout(assets.texture(assets.hudPath).width, assets.texture(assets.hudPath).height)
    private val shapes = ShapeRenderer()
    private val shadows = PieceShadowRenderer()
    private val outlines = PieceOutlineRenderer()
    private val castFlashes = CastFlashRenderer()
    private val spear = SpriteProjectileRenderer(assets,"art/animations/ares/ares_skill1.png",
        org.mobachess.presentation.animation.AresSpearFlightFactory())
    private val theft = GinsengTheftRenderer(assets)
    private val transformation = StationarySpriteEffectRenderer(assets,
        org.mobachess.presentation.animation.WukongCloudEffectFactory.PATH,
        org.mobachess.presentation.animation.WukongCloudEffectFactory())
    private val rewindVortices = StationarySpriteEffectRenderer(assets, StrixRewindVisuals.PATH, StrixRewindVortexFactory())
    private val bountyPoster = StationarySpriteEffectRenderer(assets, CrowAnimationArt.SKILL_PATH, CrowBountyEffectFactory())
    private val crowUltimate = ScreenSpriteRenderer(assets, CrowAnimationArt.ULTIMATE_PATH, CrowUltimateAnimationFactory())
    private val screenEffect = ScreenSpriteRenderer(assets, StrixUltimateAnimationFactory.PATH, StrixUltimateAnimationFactory())
    private val portals = StationarySpriteEffectRenderer(assets, LumeshardAnimationArt.PORTAL_PATH, LumeshardPortalFactory())
    private val laser = DirectedBeamRenderer(assets, LumeshardAnimationArt.LASER_PATH, LumeshardLaserFactory())
    private val clipping = PieceClipRenderer()
    private val lightning = LightningSpriteRenderer(assets)
    private val revengeSpirit = StationarySpriteEffectRenderer(assets, AresRevengeEffectFactory.PATH, AresRevengeEffectFactory())
    private val forge = StationarySpriteEffectRenderer(assets, ChronomlinForgeEffectFactory.PATH, ChronomlinForgeEffectFactory())
    private val grapple = ChronomlinGrappleRenderer(assets)
    private val ebisuHook = EbisuHookRenderer(assets)
    private val ebisuHookTimeline = org.mobachess.presentation.animation.EbisuHookTimeline()
    private val invisibility = FaunInvisibilityRenderer(assets)
    private val faunClouds = FaunCloudRenderer(assets)
    private val moleminerUltimate = MoleminerUltimateRenderer(assets)
    private val moleminerMines = MoleminerMineRenderer(assets)
    private val yarn = KikimoraYarnRenderer(assets)
    private val pot = KikimoraPotRenderer(assets)
    private val rebirth = StationarySpriteEffectRenderer(assets, org.mobachess.presentation.animation.ShivaRebirthEffectFactory.PATH, org.mobachess.presentation.animation.ShivaRebirthEffectFactory())
    private val yagaSummon = StationarySpriteEffectRenderer(assets, org.mobachess.presentation.animation.IzbaSummonEffectFactory.PATH, org.mobachess.presentation.animation.IzbaSummonEffectFactory())
    private val phoenixHatch = StationarySpriteEffectRenderer(assets, org.mobachess.presentation.animation.PhoenixHatchEffectFactory.PATH, org.mobachess.presentation.animation.PhoenixHatchEffectFactory())
    private val phoenixEgg = StationarySpriteEffectRenderer(assets, org.mobachess.presentation.animation.PhoenixEggEffectFactory.PATH, org.mobachess.presentation.animation.PhoenixEggEffectFactory())
    private val clownSplit = ClownSplitRenderer()
    private val illusionHits = org.mobachess.presentation.animation.ClownIllusionHitTimeline()
    private val illusionCloud = ClownIllusionHitRenderer(assets)
    private val clownBox = StationarySpriteEffectRenderer(assets,
        org.mobachess.presentation.animation.ClownBoxEffectFactory.PATH,
        org.mobachess.presentation.animation.ClownBoxEffectFactory())
    private val phoenixCapture = PhoenixCaptureRenderer(assets)
    private val ambush = BolotnikAmbushRenderer(assets)
    private val mud = BolotnikMudRenderer(assets)
    var threatNotice: org.mobachess.presentation.KingThreatNotice? = null
        private set
    private val lotus = ShivaLotusRenderer(assets)
    private val leshy = LeshyEffectRenderer(assets)
    private val pull = SupernovaPullRenderer(assets)
    private val shuffle = SupernovaShuffleRenderer(assets)
    private val animations = PieceAnimationTimeline()
    private val cream = Color.valueOf("F4D9A0")

    fun draw(batch: SpriteBatch, matrix: Matrix4, controller: MatchController, drag: PieceDragState, flashes: CastFlashTimeline) {
        val state = controller.session.snapshot()
        wanted.update(Gdx.graphics.deltaTime)
        val wantedTargets = state.economy().marks().map { it.targetId() }.toSet()
        val chargeIndicators = org.mobachess.presentation.LightningChargeIndicators.local(state)
        threatNotice = org.mobachess.presentation.KingThreatPresentation.local(state)
        statuses.update(controller.session,state.pieces().values.filter {
            it.position() != null && VisibilityRules.pieceVisible(state,it)
        }.associate { it.id() to org.mobachess.presentation.animation.FigureStatusAnimation.active(
            it.isStunned,it.isBlinded,state.faun().silenced(it.position())) }, Gdx.graphics.deltaTime)
        leshy.update(controller.session, state, Gdx.graphics.deltaTime)
        lotus.update(controller.session, state, Gdx.graphics.deltaTime)
        ambush.update(controller.session, state, Gdx.graphics.deltaTime)
        phoenixCapture.update(controller.session, state, Gdx.graphics.deltaTime)
        clownSplit.update(controller.session, state, Gdx.graphics.deltaTime)
        illusionHits.update(controller.session, state, Gdx.graphics.deltaTime)
        clownBox.update(controller.session, state, Gdx.graphics.deltaTime)
        phoenixEgg.update(controller.session, state, Gdx.graphics.deltaTime)
        phoenixHatch.update(controller.session, state, Gdx.graphics.deltaTime)
        yagaSummon.update(controller.session, state, Gdx.graphics.deltaTime)
        animations.update(controller.session,state,Gdx.graphics.deltaTime)
        shuffle.update(controller.session, state, Gdx.graphics.deltaTime)
        pull.update(controller.session, state, Gdx.graphics.deltaTime)
        revengeSpirit.update(controller.session, state, Gdx.graphics.deltaTime)
        forge.update(controller.session, state, Gdx.graphics.deltaTime)
        grapple.update(controller.session, state, Gdx.graphics.deltaTime)
        ebisuHookTimeline.update(controller.session, state, Gdx.graphics.deltaTime)
        invisibility.update(controller.session, state, Gdx.graphics.deltaTime)
        faunClouds.update(controller.session, state, Gdx.graphics.deltaTime)
        moleminerUltimate.update(controller.session, state, Gdx.graphics.deltaTime)
        moleminerMines.update(controller.session, state, Gdx.graphics.deltaTime)
        yarn.update(controller.session, state, Gdx.graphics.deltaTime)
        pot.update(controller.session, state, Gdx.graphics.deltaTime)
        rebirth.update(controller.session, state, Gdx.graphics.deltaTime)
        lightning.update(controller.session, state, Gdx.graphics.deltaTime)
        portals.update(controller.session, state, Gdx.graphics.deltaTime)
        laser.update(controller.session, state, Gdx.graphics.deltaTime)
        screenEffect.update(controller.session, state, Gdx.graphics.deltaTime)
        crowUltimate.update(controller.session, state, Gdx.graphics.deltaTime)
        bountyPoster.update(controller.session, state, Gdx.graphics.deltaTime)
        rewindVortices.update(controller.session, state, Gdx.graphics.deltaTime)
        theft.update(controller.session,state,Gdx.graphics.deltaTime)
        spear.update(controller.session,state,Gdx.graphics.deltaTime)
        transformation.update(controller.session, state, Gdx.graphics.deltaTime)
        batch.projectionMatrix = matrix; shapes.projectionMatrix = matrix
        batch.begin()
        batch.color = Color.WHITE
        batch.draw(assets.texture(assets.matchBackgroundPath), 0f, 0f, 1600f, 900f)
        batch.draw(assets.texture(assets.boardPath), geometry.x, geometry.y, geometry.width, geometry.height)
        coordinates.draw(batch, geometry)
        batch.end()
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        controller.highlights.forEach { cell(it, Color(.35f, .95f, .64f, .30f)) }
        controller.selected?.let { cell(it, Color(1f, .72f, .18f, .30f)) }

        
        shapes.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
        batch.begin()
        ambush.drawGround(batch, state, geometry)
        state.terrain().cells().filterValues { it.kind() == game.terrain.MudCell.Kind.MUD }.keys.forEach {
            mud.draw(batch, geometry, it)
        }
        threatNotice?.squares?.forEach {
            kingHighlight.draw(batch, geometry, it, Color(1f, .12f, .10f, .48f))
        }
        shuffle.draw(batch, geometry)
        pull.draw(batch, geometry)
        leshy.drawVines(batch, geometry)
        faunClouds.drawGround(batch, geometry)
        moleminerMines.drawBombs(batch, state, geometry)
        val trees = state.mechanics().get(LeshyMechanic.KEY).trees()
        castFlashes.draw(batch, flashes.active, state, geometry)
        lightning.draw(batch, geometry, LightningPlane.GROUND)
        portals.draw(batch, geometry, SpriteEffectLayer.BEHIND)
        phoenixCapture.draw(batch, geometry)
        yarn.drawWraps(batch, state, geometry, front = false)
        val visiblePieces = state.pieces().values.filter { it.position() != null && invisibility.opacity(state, it) > 0f && org.mobachess.presentation.animation.ShivaRebirthEffectFactory.isRevealed(it.id(), rebirth.effects()) && org.mobachess.presentation.animation.IzbaSummonEffectFactory.isRevealed(it.id(), yagaSummon.effects()) }
        val retainedPieces = (clownSplit.retainedPieces() + phoenixCapture.retainedPieces() + revengeSpirit.retainedPieces() + lightning.retainedPieces() + moleminerUltimate.retainedPieces())
            .filter { state.pieces()[it.id()]?.isRemoved == true }.distinctBy { it.id() }
        (visiblePieces + retainedPieces + ambush.retainedPieces().filter { state.pieces()[it.id()]?.status() == game.state.PieceState.Status.HIDDEN_BOG })
            .sortedWith(compareBy<game.state.PieceState> { if (drag.isFloating(it.id()) || animations.isPlaying(it.id()) || illusionHits.isPlaying(it.id())) 1 else 0 }
                .thenByDescending { geometry.display(it.position()).row }.thenBy { it.position().column })
            .forEach { actual ->
                val piece = ClownView.displayed(state, actual)
                val square = piece.position()
                val home = geometry.anchor(square)
                val animatedPoses = illusionHits.pose(actual.id(), geometry)?.let { listOf(it) } ?: pull.pose(actual.id(), square, geometry)?.let { listOf(it) } ?: clownSplit.pose(actual.id(), geometry)?.let { listOf(it) } ?: phoenixCapture.pose(actual.id(), geometry)?.let { listOf(it) } ?: shuffle.pose(actual.id(), square, geometry)?.let { listOf(it) } ?: animations.poses(actual.id(), geometry)
                val poses = animatedPoses ?: listOf(PiecePose(home, home, 0f, 1f - geometry.display(square).row * .027f))
                poses.filter { it.opacity > 0f }.forEach { pose ->
                    val opacity = pose.opacity * illusionHits.opacity(actual.id()) * invisibility.opacity(state, actual) * if (moleminerMines.replacesModel(state, actual)) 0f else 1f
                    val anchor = drag.anchor(actual.id(), pose.anchor)
                    val ground = pose.ground
                    val rotation = if (drag.isFloating(actual.id())) drag.rotation(actual.id()) else pose.rotation
                    val scale = pose.depth
                    val width = 85f * scale * pose.sizeScale
                    val model = clownBox.modelFor(pot.modelFor(transformation.modelFor(forge.modelFor(yagaSummon.modelFor(phoenixEgg.modelFor(phoenixHatch.modelFor(piece)))))))
                    val region = assets.sprite(model)
                    val modelScale = scale * pose.sizeScale
                    var wantedBounds: CrowWantedRenderer.ModelBounds? = null
                    shadows.draw(batch, model, ground, width, scale, opacity)
                    val previousTransform = if (drag.isFloating(actual.id()) || animatedPoses != null) Matrix4(batch.transformMatrix) else null
                    if (previousTransform != null) {
                        batch.transformMatrix = Matrix4(previousTransform).translate(anchor.x, anchor.y, 0f)
                            .rotate(0f, 0f, 1f, rotation).translate(-anchor.x, -anchor.y, 0f)
                    }
                    clipping.draw(batch, pose.clipBelowGround, ground.y) {
                        batch.setColor(1f, 1f, 1f, opacity)
                        when {
                            trees.containsKey(piece.id()) -> {
                                leshy.drawTree(batch, model, anchor, scale, pose.sizeScale, opacity)
                                wantedBounds = CrowWantedRenderer.ModelBounds(anchor.x-48f*modelScale,anchor.y,96f*modelScale,120f*modelScale)
                            }
                            model.isPotted -> {
                                pot.drawModel(batch, anchor, scale, pose.sizeScale, opacity)
                                wantedBounds = CrowWantedRenderer.ModelBounds(anchor.x-40f*modelScale,anchor.y,80f*modelScale,80f*modelScale)
                            }
                            state.mechanics().get(ShivaMechanic.KEY).lotuses().containsKey(piece.id()) -> {
                                lotus.draw(batch, piece.id(), anchor, scale, pose.sizeScale, opacity)
                                wantedBounds = CrowWantedRenderer.ModelBounds(anchor.x-50f*modelScale,anchor.y,100f*modelScale,90f*modelScale)
                            }
                            region != null -> {
                                val size = BoardFigureLayout.fit(region.regionWidth,region.regionHeight,
                                    scale*pose.sizeScale,assets.boardHeightRatio(model))
                                val fit = size.height/region.regionHeight
                                val spriteX = anchor.x - region.regionWidth * fit * assets.spriteAnchorX(region)
                                wantedBounds = CrowWantedRenderer.ModelBounds(spriteX,anchor.y,size.width,size.height)
                                if (model.hero() == game.heroes.HeroType.NONE) {
                                    outlines.draw(batch, region, spriteX, anchor.y,
                                        region.regionWidth * fit, region.regionHeight * fit, 1.25f * scale, opacity)
                                }
                                batch.draw(region, spriteX, anchor.y, region.regionWidth*fit, region.regionHeight*fit)
                                statuses.draw(batch,actual.id(),model.hero().name,spriteX,anchor.y,
                                    region.regionWidth*fit,region.regionHeight*fit,scale*pose.sizeScale,opacity,
                                    face = model.type().simpleName != "Egg")
                            }
                            else -> label(batch, piece.type().simpleName, anchor, scale, opacity)
                        }
                        if (model.hero() != game.heroes.HeroType.NONE && region != null &&
                            !trees.containsKey(piece.id()) && !model.isPotted && !model.isBoxed &&
                            !state.mechanics().get(ShivaMechanic.KEY).lotuses().containsKey(piece.id()) &&
                            settings?.showPieceType != false) {
                            pieceTypeBadges.draw(batch, model.type().simpleName, model.color(), anchor,
                                scale * pose.sizeScale, opacity)
                        }
                    }
                    if (previousTransform != null) batch.transformMatrix = previousTransform
                    if (actual.id() in wantedTargets) wantedBounds?.let { wanted.draw(batch, it, modelScale, opacity) }
                    wantedBounds?.let { bounds ->
                        chargeBadges.draw(batch, bounds.x, bounds.y, bounds.width, bounds.height, modelScale, opacity,
                            chargeIndicators[actual.id()].orEmpty())
                    }
                }
            }
        yarn.drawWraps(batch, state, geometry, front = true)
        yarn.drawFlight(batch, state, geometry)
        pot.drawEffect(batch, state, geometry)
        clownBox.draw(batch, geometry, filter = { playing ->
            state.pieces()[playing.effect.subjectId]?.let {
                it.position() != null && invisibility.opacity(state, it) > 0f
            } == true
        })
        illusionHits.active.forEach { playing ->
            state.pieces()[playing.animation.illusionId]?.takeIf { invisibility.opacity(state, it) > 0f }?.let {
                illusionCloud.draw(batch, geometry, playing.animation.square, playing.age, invisibility.opacity(state, it))
            }
        }
        portals.draw(batch, geometry, SpriteEffectLayer.IN_FRONT)
        laser.draw(batch, geometry)
        lightning.draw(batch, geometry, LightningPlane.SKY)
        bountyPoster.draw(batch, geometry)
        rewindVortices.draw(batch, geometry)
        transformation.draw(batch, geometry)
        spear.draw(batch,geometry)
        theft.draw(batch,geometry)
        grapple.draw(batch, geometry)
        ebisuHookTimeline.active.forEach { ebisuHook.draw(batch, geometry, it.plan, it.age) }
        forge.draw(batch, geometry)
        revengeSpirit.draw(batch, geometry)
        invisibility.draw(batch, geometry)
        faunClouds.drawBottle(batch, geometry)
        moleminerUltimate.draw(batch, geometry)

        phoenixEgg.draw(batch, geometry)
        phoenixHatch.draw(batch, geometry)
        rebirth.draw(batch, geometry)
        yagaSummon.draw(batch, geometry)
        moleminerMines.drawEffects(batch, state, geometry)
        batch.color = Color.WHITE
        val hud = hudLayout.bounds
        batch.draw(assets.texture(assets.hudPath), hud.x, hud.y, hud.width, hud.height)
        val selected = controller.selected?.let(state::pieceAt)
        selected?.let { piece ->
            val region = assets.heroPortrait(piece.hero()) ?: assets.sprite(transformation.modelFor(piece))
            region?.let { portraitRenderer.draw(batch, it, hudLayout.portrait) }
        }
        assets.small.color=cream
        assets.small.draw(batch,"${if(state.active()==FigureColor.WHITE) "БЕЛЫЕ" else "ЧЁРНЫЕ"} • ХОД ${state.turn().number()}",hud.x + 55f,257f)
        selected?.let { piece ->
            assets.small.draw(batch,"КД ${piece.cooldown()} • Ульта ${piece.ultimateCharge()}",hud.x + 55f,226f)
        }
        batch.end()
    }

    fun drawOverlay(batch: SpriteBatch, matrix: Matrix4, width: Float, height: Float) {
        batch.projectionMatrix = matrix
        batch.begin()
        screenEffect.draw(batch, width, height)
        crowUltimate.draw(batch, width, height)
        batch.end()
    }

    private fun label(batch: SpriteBatch, text: String, point: Point, scale: Float, opacity: Float = 1f) {
        assets.small.color=Color.valueOf("F7D68C").also { it.a = opacity }
        assets.small.draw(batch,text,point.x-25*scale,point.y+36*scale)
    }
    private fun cell(square: Position, color: Color) {
        val v=geometry.corners(square); shapes.color=color
        shapes.triangle(v[0].x,v[0].y,v[1].x,v[1].y,v[2].x,v[2].y)
        shapes.triangle(v[0].x,v[0].y,v[2].x,v[2].y,v[3].x,v[3].y)
    }
    fun dispose() { illusionCloud.dispose(); statuses.dispose(); clownBox.dispose(); pull.dispose(); phoenixHatch.dispose(); phoenixEgg.dispose(); phoenixCapture.dispose(); ambush.dispose(); yagaSummon.dispose(); lotus.dispose(); leshy.dispose(); shuffle.dispose(); rebirth.dispose(); pot.dispose(); yarn.dispose(); moleminerMines.dispose(); moleminerUltimate.dispose(); faunClouds.dispose(); invisibility.dispose(); forge.dispose(); revengeSpirit.dispose(); portals.dispose(); laser.dispose(); clipping.dispose(); bountyPoster.dispose(); crowUltimate.dispose(); screenEffect.dispose(); transformation.dispose(); rewindVortices.dispose(); castFlashes.dispose(); shadows.dispose(); shapes.dispose() }
}

