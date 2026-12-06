package org.mobachess.presentation.animation

import com.badlogic.gdx.math.Interpolation

/** Кадры и вес смешивания отделены от способа рисования текстуры. */
data class SpriteFrameSample(val current: Int, val next: Int, val blend: Float = 0f) {
    companion object {
        fun interpolated(progress: Float, frameCount: Int): SpriteFrameSample {
            val position = progress.coerceIn(0f, 1f) * (frameCount - 1)
            val current = position.toInt()
            return SpriteFrameSample(current, (current + 1).coerceAtMost(frameCount - 1),
                Interpolation.smooth.apply(position - current))
        }
    }
}
