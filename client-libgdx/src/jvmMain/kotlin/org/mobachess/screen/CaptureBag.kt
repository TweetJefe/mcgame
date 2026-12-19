package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils.PI
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Scaling
import model.FigureColor
import org.mobachess.assets.GameAssets
import org.mobachess.assets.MatchHudArt
import org.mobachess.assets.setUiFontScale
import org.mobachess.presentation.CaptureLosses
import org.mobachess.presentation.LostPiece
import org.mobachess.render.BoardGeometry
import org.mobachess.render.Point
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

internal fun GameAssets.lossLabel(text: String, scale: Float, color: String = "FFE8BF") =
    Label(text, Label.LabelStyle(clockFont, Color.valueOf(color))).apply {
        setUiFontScale(scale)
        setAlignment(Align.center)
    }

internal fun GameAssets.fill(hex: String) = TextureRegionDrawable(TextureRegion(pixel)).tint(Color.valueOf(hex))

internal class CaptureBag(
    private val assets: GameAssets,
    private val geometry: BoardGeometry,
    private val losses: CaptureLosses,
    private val retained: (Long) -> Boolean = { false },
    private val onOpen: () -> Unit
) : Button(ButtonStyle()) {
    private data class Flight(val piece: LostPiece, val sprite: TextureRegion, val start: Point, var age: Float)

    private val frames = LossFrames()
    val window = LossWindow(assets, frames)
    fun dispose() = frames.dispose()
    private val bag = TextureRegion(assets.texture(MatchHudArt.CAPTURE_BAG))
    private val flights = mutableListOf<Flight>()
    private val white = assets.lossLabel("0", 1f)
    private val black = assets.lossLabel("0", 1f)
    private var shown: List<LostPiece>? = null
    private var bounce = 1f
    private val vertices = FloatArray(20)

    init {
        name = "capture-bag"
        setBounds(137f, 275f, 216f, 280f)
        setProgrammaticChangeEvents(false)
        addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent, actor: Actor) {
                onOpen()
                window.open()
            }
        })
        val counts = Table().apply {
            background = frames.counter
            fun counter(side: FigureColor, count: Label) {
                add(Image(assets.regularSprite("pawn", side)).apply { setScaling(Scaling.fit) }).size(26f, 33f)
                add(count).width(37f)
            }
            counter(FigureColor.WHITE, white)
            add(Image(assets.fill("C38E43"))).size(1f, 27f).pad(0f, 9f, 0f, 9f)
            counter(FigureColor.BLACK, black)
        }
        bottom()
        add(counts).size(168f, 46f).padBottom(5f).row()
        add(assets.lossLabel("Потери", .85f)).height(37f)
    }

    fun refresh(viewer: FigureColor? = null) {
        if (shown === losses.pieces && window.viewer == viewer) return
        shown = losses.pieces
        flights.removeAll { it.piece !in losses.pieces }
        val origins = losses.takeDepartures()
        for (piece in losses.pieces) {
            val square = origins[piece.id] ?: continue
            val sprite = assets.sprite(piece.hero, piece.body, piece.side, piece.pocketWarrior) ?: continue
            flights.add(Flight(piece, sprite, geometry.anchor(square), if (retained(piece.id)) -1f else 0f))
        }
        updateCounts()
        window.refresh(losses.pieces, viewer, losses.partial)
    }

    private fun updateCounts() {
        fun count(side: FigureColor) = losses.pieces.count { it.side == side } - flights.count { it.piece.side == side }
        white.setText(count(FigureColor.WHITE))
        black.setText(count(FigureColor.BLACK))
    }

    override fun act(delta: Float) {
        super.act(delta)
        bounce += delta / .31f
        for (flight in flights) {
            // Пока текущая анимация хода рисует жертву, у мешочка нет второй копии.
            if (flight.age < 0f) {
                if (retained(flight.piece.id)) continue
                flight.age = .135f
            }
            flight.age += delta
        }
        if (flights.removeAll { it.age >= .82f }) {
            bounce = 0f
            updateCounts()
        }
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        val old = batch.packedColor
        batch.setColor(1f, 1f, 1f, parentAlpha)
        val shake = if (bounce < 1f) sin(bounce * PI * 2.35f) * exp(-3.4f * bounce) else 0f
        val hover = if (isPressed) -4f else if (isOver && !isDisabled) 5f else 0f
        val bottom = y + 81f + hover
        batch.setColor(0f, 0f, 0f, .27f * parentAlpha)
        batch.draw(bag, x + 3f, bottom - 6f, 216f, 216f)
        batch.setColor(1f, 1f, 1f, parentAlpha)
        batch.draw(bag, x, bottom, 108f, 42f, 216f, 216f, 1f + shake * .1f, 1f - shake * .15f, -5f * shake)
        var falling = false
        for (flight in flights) {
            val p = ((flight.age - .135f) / .685f).coerceIn(0f, 1f)
            if (flight.age < 0f) continue
            val sx = flight.start.x
            val sy = flight.start.y
            val tx = x + 106f
            val px = tx + (sx - tx) * (1f - p).pow(1.68f)
            val arc = min(174f, (795f - sy) * .68f + 48f)
            val py = sy + (bottom + 74f - sy) * p + 4f * arc * p * (1f - p)
            val sprite = flight.sprite
            val target = if (flight.piece.body == "PAWN") 67f else 96f
            val scale = min(90f / sprite.regionWidth, target / sprite.regionHeight) * (1f - .39f * p)
            val w = sprite.regionWidth * scale
            batch.draw(sprite, px - w / 2f, py, w / 2f, 0f, w, sprite.regionHeight * scale, 1f, 1f, 36.7f * sin(PI * p))
            if (p > .68f) falling = true
        }
        if (falling) drawFront(batch, bottom)
        batch.packedColor = old
        super.draw(batch, parentAlpha)
    }

    // Повторно рисуем участок ткани от передней кромки до дна по координатам исходного PNG.
    private fun drawFront(batch: Batch, bottom: Float) {
        fun vertex(i: Int, u: Float, v: Float) {
            vertices[i] = x + 216f * u
            vertices[i + 1] = bottom + 216f * (1f - v)
            vertices[i + 2] = batch.packedColor
            vertices[i + 3] = u
            vertices[i + 4] = v
        }
        for (i in 0 until lip.size - 2 step 2) {
            val left = lip[i] / 1254f
            val right = lip[i + 2] / 1254f
            vertex(0, left, .86f)
            vertex(5, left, lip[i + 1] / 1254f)
            vertex(10, right, lip[i + 3] / 1254f)
            vertex(15, right, .86f)
            batch.draw(bag.texture, vertices, 0, 20)
        }
    }

    private companion object {
        val lip = intArrayOf(325,370, 349,378, 365,389, 377,411, 383,422, 401,426, 425,435, 459,453,
            476,460, 499,464, 526,454, 553,446, 574,444, 597,447, 650,460, 680,462, 738,466, 771,455,
            792,446, 822,430, 845,422, 870,415, 885,399, 932,369)
    }
}
