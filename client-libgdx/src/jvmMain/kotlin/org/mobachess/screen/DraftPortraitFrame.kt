package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import org.mobachess.assets.GameAssets

enum class DraftPortraitStyle(val brightness: Float, color: String) {
    FREE(1f, "FFFFFF"),
    LOCKED(.36f, "B6A690"),
    ALLY(.68f, "4BF3B1"),
    ENEMY(.68f, "FF7461"),
    BANNED(.55f, "D59B89"),
    SELECTED(1f, "FFDA62");

    val accent: Color = Color.valueOf(color)
}

/** Обрамление вписано в вырез каменной рамки и не меняет область нажатия портрета. */
class DraftPortraitFrame(private val assets: GameAssets, val style: DraftPortraitStyle) {
    val inset = when (style) {
        DraftPortraitStyle.ALLY, DraftPortraitStyle.ENEMY, DraftPortraitStyle.SELECTED -> 4f
        else -> 0f
    }
    private val accent = style.accent
    private val edge = Color(accent).mul(.42f, .34f, .35f, 1f)
    private val gleam = Color(accent).lerp(Color.WHITE, .55f)

    fun backing(batch: Batch, portrait: DraftPortraitActor, alpha: Float) {
        if (inset == 0f) return
        with(portrait) {
            assets.uiShapes.draw(batch) {
                fun rim(offset: Float, tint: Color) {
                    batch.setColor(tint.r, tint.g, tint.b, alpha)
                    assets.uiShapes.chamfer(batch, x + offset, y + offset, width - 2 * offset,
                        height - 2 * offset, width * .08f - offset * .5f)
                }
                rim(-1f, edge)
                rim(0f, accent)
                rim(2f, gleam)
                rim(3f, BACKGROUND)
            }
        }
    }

    fun mark(batch: Batch, portrait: DraftPortraitActor, alpha: Float) {
        if (style == DraftPortraitStyle.SELECTED) return
        val cx = portrait.x + portrait.width / 2f
        val cy = portrait.y + if (style == DraftPortraitStyle.BANNED) portrait.height / 2f else 6f
        val previous = batch.packedColor
        fun stroke(dx: Float, dy: Float, length: Float, thickness: Float, angle: Float, tint: Color, opacity: Float = 1f) {
            batch.setColor(tint.r, tint.g, tint.b, alpha * opacity)
            batch.draw(assets.pixel, cx + dx - length / 2, cy + dy - thickness / 2,
                length / 2, thickness / 2, length, thickness, 1f, 1f, angle, 0, 0, 1, 1, false, false)
        }
        try {
            if (style == DraftPortraitStyle.BANNED) {
                for (direction in DIRECTIONS) {
                    val angle = direction * 46f
                    stroke(0f, 0f, 85f, 7f, angle, Color.BLACK, .72f)
                    stroke(0f, 0f, 83f, 4f, angle, accent, .86f)
                }
                return
            }
            assets.uiShapes.draw(batch) {
                batch.setColor(accent.r, accent.g, accent.b, alpha)
                assets.uiShapes.chamfer(batch, cx - 17f, cy - 11f, 34f, 22f, 7f)
                batch.setColor(edge.r * .5f, edge.g * .5f, edge.b * .5f, alpha)
                assets.uiShapes.chamfer(batch, cx - 15.5f, cy - 9.5f, 31f, 19f, 6f)
                if (style == DraftPortraitStyle.LOCKED) {
                    batch.setColor(gleam.r, gleam.g, gleam.b, alpha)
                    assets.uiShapes.rectangle(batch, cx - 5f, cy - 2f, 10f, 9f, 5f)
                    batch.setColor(BACKGROUND.r, BACKGROUND.g, BACKGROUND.b, alpha)
                    assets.uiShapes.rectangle(batch, cx - 3f, cy - 2f, 6f, 7f, 3f)
                    batch.setColor(gleam.r, gleam.g, gleam.b, alpha)
                    assets.uiShapes.rectangle(batch, cx - 7f, cy - 7f, 14f, 8f, 1.5f)
                }
            }
            if (style == DraftPortraitStyle.LOCKED) return
            if (style == DraftPortraitStyle.ALLY) {
                stroke(-4.7f, -1.6f, 9f, 3.4f, -45f, gleam)
                stroke(2.6f, .3f, 15f, 3.4f, 45f, gleam)
            } else {
                for (direction in DIRECTIONS) {
                    stroke(0f, 0f, 19f, 2.4f, direction * 45f, gleam)
                    stroke(-direction * 4f, -4f, 7f, 2f, -direction * 45f, gleam)
                }
            }
        } finally {
            batch.packedColor = previous
        }
    }

    private companion object {
        val BACKGROUND = Color.valueOf("201C1C")
        val DIRECTIONS = floatArrayOf(-1f, 1f)
    }
}
