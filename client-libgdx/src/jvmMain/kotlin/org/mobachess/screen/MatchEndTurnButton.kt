package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import org.mobachess.assets.GameAssets
import org.mobachess.assets.TurnClockArt
import org.mobachess.match.state.OnlineClock
import org.mobachess.match.state.OnlineSide
import kotlin.math.min
import kotlin.math.roundToInt

/** Нажатие утапливает шток сразу. Подъём второго и переход света ждут подтверждённого хода. */
internal class TurnClockMotion {
    private var white: Boolean? = null
    private var pending = false
    private var pressAge = 1f
    private var switchAge = 1f
    private var releaseAge = 1f
    private var rebound = 0f

    fun press() {
        pressAge = 0f
    }

    fun sync(whiteActive: Boolean?, waiting: Boolean) {
        if (white == null || whiteActive == null) {
            switchAge = 1f
            pressAge = 1f
            releaseAge = 1f
        } else if (white != whiteActive) {
            switchAge = if (pending) min(pressAge, .108f) else 0f
            releaseAge = 1f
        } else if (pending && !waiting) {
            // Отклонение или пропуск хода соперника — возвращаем ту же клавишу.
            rebound = depth(whiteActive)
            releaseAge = 0f
        }
        pending = waiting
        white = whiteActive
    }

    fun advance(delta: Float) {
        pressAge += delta
        switchAge += delta
        releaseAge += delta
    }

    private fun progress(age: Float, duration: Float) = (age / duration).coerceIn(0f, 1f)

    val plate: Float get() = progress(pressAge, .085f) *
        if (pending) 1f else 1f - progress(min(pressAge - .14f, releaseAge), .14f)

    fun depth(left: Boolean): Float {
        if (white == null) return 1f
        if (left != white) {
            val t = progress(switchAge, .108f)
            return t * t
        }
        if (pending) {
            val t = progress(pressAge, .108f)
            return t * t
        }
        val rise = progress(min(switchAge - .135f, releaseAge), .215f)
        val start = if (releaseAge < .215f) rebound else 1f
        return start * (1f - rise) * (1f - rise) * (1f - 2.6f * rise)
    }

    fun light(left: Boolean): Float {
        if (white == null) return 0f
        val mix = Interpolation.smooth.apply(progress(switchAge - .11f, .255f))
        return if (left == white) mix else 1f - mix
    }
}

/** Серверный снимок остаётся источником времени, между снимками меняется только индикация. */
internal class MatchClockReading {
    private var sample: OnlineClock? = null
    private var receivedAt = 0L
    private var stoppedAt: Long? = null

    fun sync(clock: OnlineClock?, now: Long, live: Boolean = true) {
        if (sample !== clock) {
            sample = clock
            receivedAt = now
            stoppedAt = null
        }
        if (!live && stoppedAt == null) stoppedAt = now
    }

    fun nanos(side: OnlineSide, now: Long): Long? {
        val clock = sample ?: return null
        val base = if (side == OnlineSide.WHITE) clock.whiteNs else clock.blackNs
        val elapsed = if (clock.runningSide == side) ((stoppedAt ?: now) - receivedAt).coerceAtLeast(0) else 0L
        return (base.coerceAtLeast(0) - elapsed).coerceAtLeast(0)
    }
}

internal class MatchEndTurnButton(private val assets: GameAssets, private val action: () -> Unit) :
    Button(ButtonStyle()) {
    private val motion = TurnClockMotion()
    private val left = Dial(319f, Color.valueOf("231B16"))
    private val right = Dial(705f, Color.valueOf("FFEBC3"))
    private val font = assets.clockFont

    init {
        name = "online-end-turn"
        isDisabled = true
        setProgrammaticChangeEvents(false)
        addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) = activate()
        })
    }

    fun refresh(whiteActive: Boolean?, whiteNs: Long?, blackNs: Long?, available: Boolean, waiting: Boolean = false) {
        motion.sync(whiteActive, waiting)
        left.update(whiteNs)
        right.update(blackNs)
        isDisabled = !available
    }

    fun activate() {
        if (isDisabled) return
        motion.press()
        action()
    }

    override fun act(delta: Float) {
        super.act(delta)
        motion.advance(delta)
    }

    private class Dial(val center: Float, val ink: Color) {
        val layout = GlyphLayout()
        var text = "∞"
        private var seconds = -1L
        fun update(ns: Long?) {
            val positive = ns?.coerceAtLeast(0)
            val next = if (positive == null) -1L else if (positive == 0L) 0L else (positive - 1) / 1_000_000_000 + 1
            if (next == seconds) return
            seconds = next
            text = if (seconds < 0) "∞" else (seconds / 60).toString().padStart(2, '0') +
                ":" + (seconds % 60).toString().padStart(2, '0')
        }
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        val saved = batch.packedColor
        val alpha = color.a * parentAlpha
        val scale = width / 1024f
        val top = y + height
        // Позиции в координатах исходника clock.json. Нижняя часть штока уходит в гнездо.
        fun layer(path: String, px: Float, py: Float, opacity: Float = 1f, tint: Float = 1f, clip: Int = 1024) {
            if (opacity <= 0f) return
            val texture = assets.texture(path)
            val h = min(texture.height, clip)
            batch.setColor(tint, tint, tint, alpha * opacity)
            batch.draw(texture, x + px * scale, top - (py + h) * scale, texture.width * scale, h * scale,
                0, 0, texture.width, h, false, false)
        }
        layer(TurnClockArt.BODY, 50f, 196f, .43f, 0f)
        layer(TurnClockArt.BODY, 50f, 172f)
        fun side(isLeft: Boolean, dial: Dial) {
            val glow = motion.light(isLeft)
            layer(TurnClockArt.DIAL_LIGHT, dial.center - 213f, 286f, glow)
            val center = if (isLeft) 330f else 695f
            layer(TurnClockArt.SOCKET_LIGHT, center - 130f, 163f, glow)
            val cap = if (isLeft) TurnClockArt.WHITE else TurnClockArt.BLACK
            val py = (69 + 74 * motion.depth(isLeft)).roundToInt()
            layer(cap, center - 95f, py.toFloat(), clip = 240 - py)
            font.data.setScale(if (dial.text == "∞") scale * 2.4f else scale)
            font.setColor(dial.ink.r, dial.ink.g, dial.ink.b, alpha)
            val layout = dial.layout
            layout.setText(font, dial.text)
            if (layout.width > 268 * scale) {
                font.data.setScale(scale * (268 * scale / layout.width))
                layout.setText(font, dial.text)
            }
            font.draw(batch, layout, x + dial.center * scale - layout.width / 2f, top - 499 * scale + layout.height / 2f)
        }
        side(true, left)
        side(false, right)
        val press = if (!isDisabled && isPressed) 1f else motion.plate
        val offset = press * 6f
        val brightness = if (isDisabled) .54f else 1f - press * .18f
        layer(TurnClockArt.END_TURN, 127f, 705f + offset, tint = brightness)
        if (!isDisabled) {
            layer(TurnClockArt.END_LIGHT, 97f, 675f + offset, (if (isOver) 1f else .72f) * (1f - press))
        }
        batch.packedColor = saved
    }
}
