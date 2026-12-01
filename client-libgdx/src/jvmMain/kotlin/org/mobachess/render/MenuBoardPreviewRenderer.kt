package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import game.heroes.HeroType
import model.FigureColor
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.WukongCloudEffectFactory
import org.mobachess.presentation.menu.MenuBoardPreviewState
import org.mobachess.presentation.menu.MenuPreviewMode

/** Только оформление меню: не создаёт матч, не расходует способности и не меняет движок. */
class MenuBoardPreviewRenderer(private val assets: GameAssets) {
    private data class Piece(val file: Int, val rank: Int, val body: String, val side: FigureColor)
    private val state = MenuBoardPreviewState()
    private val geometry = MenuBoardGeometry()
    private val outlines = PieceOutlineRenderer()
    private val blender = SpriteFrameBlender()
    private val cloudTexture = assets.texture(WukongCloudEffectFactory.PATH)
    private val cloud = TextureRegion.split(cloudTexture, cloudTexture.width / 4, cloudTexture.height / 4).flatMap { it.toList() }
    private val shadow = makeShadow()
    private val opening = buildList {
        val back = listOf("rook", "knight", "bishop", "queen", "king", "bishop", "knight", "rook")
        for (file in 0..7) {
            add(Piece(file, 0, back[file], FigureColor.WHITE))
            add(Piece(file, 1, "pawn", FigureColor.WHITE))
            add(Piece(file, 6, "pawn", FigureColor.BLACK))
            add(Piece(file, 7, back[file], FigureColor.BLACK))
        }
    }.sortedByDescending { geometry.pieceAnchor(it.file, it.rank).y }

    fun hover(button: String, entered: Boolean) {
        val mode = when (button) {
            "play" -> MenuPreviewMode.OPENING
            "heroes" -> MenuPreviewMode.WUKONG
            else -> MenuPreviewMode.NONE
        }
        if (entered) state.select(mode)
        else if (state.mode == mode) state.select(MenuPreviewMode.NONE)
    }

    fun update(delta: Float) = state.update(delta)

    fun draw(batch: SpriteBatch) {
        val saved = batch.packedColor
        try {
            if (state.openingOpacity > .005f) drawOpening(batch)
            if (state.heroOpacity > .005f) drawHero(batch)
        } finally { batch.setPackedColor(saved) }
    }

    private fun drawOpening(batch: SpriteBatch) {
        opening.forEach { piece ->
            val delay = piece.file * .035f + (if (piece.body == "pawn") .12f else 0f) +
                (if (piece.side == FigureColor.BLACK) .06f else 0f)
            val t = ((state.openingAge - delay) / .5f).coerceIn(0f, 1f)
            val eased = t * t * (3f - 2f * t)
            val opacity = state.openingOpacity * t
            if (opacity <= .005f) return@forEach
            val region = assets.regularSprite(piece.body, piece.side) ?: return@forEach
            val ground = geometry.pieceAnchor(piece.file, piece.rank)
            val depth = (1f - piece.rank * .018f) * 1.18f
            val height = when (piece.body) {
                "pawn" -> 36f
                "rook" -> 46f
                "knight" -> 50f
                "bishop" -> 52f
                "queen" -> 57f
                else -> 60f
            } * depth
            val direction = if (piece.side == FigureColor.WHITE) -1f else 1f
            val anchor = Point(ground.x + direction * (1f - eased) * 24f, ground.y + (1f - eased) * 26f)
            drawShadow(batch, ground, 29f * depth, opacity)
            drawModel(batch, region, anchor, 40f * depth, height, opacity)
        }
    }

    private fun drawHero(batch: SpriteBatch) {
        val ground = geometry.point(4f, 3.7f)
        val reveal = ((state.heroAge - .43f) / .18f).coerceIn(0f, 1f)
        val opacity = state.heroOpacity * reveal
        assets.heroSprite(HeroType.SUN_WUKONG)?.let { region ->
            drawShadow(batch, ground, 68f, opacity)
            drawModel(batch, region, ground, 110f, 135f, opacity)
        }
        if (state.heroAge < WukongCloudEffectFactory.DURATION) {
            val frame = (state.heroAge / WukongCloudEffectFactory.DURATION * 15f).coerceIn(0f, 15f)
            val index = frame.toInt()
            val fade = minOf((state.heroAge / .08f).coerceIn(0f, 1f),
                ((WukongCloudEffectFactory.DURATION - state.heroAge) / .15f).coerceIn(0f, 1f))
            batch.setColor(1f, 1f, 1f, state.heroOpacity * fade)
            blender.draw(batch, cloud[index], cloud[(index + 1).coerceAtMost(15)], frame - index) {
                batch.draw(cloud[index], ground.x - 90f, ground.y - 16f, 180f, 180f)
            }
        }
    }

    private fun drawModel(batch: SpriteBatch, region: TextureRegion, anchor: Point, width: Float, height: Float, opacity: Float) {
        val fit = minOf(width / region.regionWidth, height / region.regionHeight)
        val w = region.regionWidth * fit
        val h = region.regionHeight * fit
        val x = anchor.x - w * assets.spriteAnchorX(region)
        outlines.draw(batch, region, x, anchor.y, w, h, .65f, opacity)
        batch.setColor(1f, 1f, 1f, opacity)
        batch.draw(region, x, anchor.y, w, h)
    }

    private fun drawShadow(batch: SpriteBatch, point: Point, width: Float, opacity: Float) {
        batch.setColor(1f, 1f, 1f, opacity)
        batch.draw(shadow, point.x - width / 2, point.y - width * .13f, width, width * .32f)
    }

    private fun makeShadow(): Texture {
        val image = Pixmap(64, 32, Pixmap.Format.RGBA8888)
        for (y in 0 until 32) for (x in 0 until 64) {
            val dx = (x - 31.5f) / 32f
            val dy = (y - 15.5f) / 16f
            val alpha = (1f - dx * dx - dy * dy).coerceAtLeast(0f)
            image.drawPixel(x, y, Color.rgba8888(0f, 0f, 0f, alpha * alpha * .35f))
        }
        return Texture(image).also { image.dispose() }
    }

    fun dispose() { shadow.dispose(); blender.dispose() }
}
