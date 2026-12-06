package org.mobachess.presentation.animation

import com.badlogic.gdx.math.Interpolation

/** Арт содержит 16 кадров по строкам: вращение монеты и рассыпание искр. */
object BountyCoinAnimation {
    const val PATH = "art/environments/env_animations/coin_animation.png"
    const val DURATION = .95f
    const val COLUMNS = 4
    const val ROWS = 4
    data class Pose(val rise: Float,val drift: Float,val opacity: Float,val frame: Int)

    fun pose(age: Float): Pose {
        val progress = (age / DURATION).coerceIn(0f,1f)
        val rise = Interpolation.pow2Out.apply(progress) * 150f
        val alpha = minOf((age/.07f).coerceIn(0f,1f),((DURATION-age)/.22f).coerceIn(0f,1f))
        val frame = (progress * (COLUMNS*ROWS-1)).toInt().coerceIn(0,COLUMNS*ROWS-1)
        return Pose(rise,18f*progress,alpha,frame)
    }
}
