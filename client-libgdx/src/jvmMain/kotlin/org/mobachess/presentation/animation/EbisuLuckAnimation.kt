package org.mobachess.presentation.animation

import kotlin.math.floor

object EbisuLuckAnimation {
    const val ABILITY = "EBISU_LUCK"
    const val EFFECT = "ebisu.luck"
    const val DURATION = 3.2f
    const val FIRST_STOP = 1.65f
    const val STOP_INTERVAL = .3f
    val lastStop get() = FIRST_STOP + 2 * STOP_INTERVAL

    data class Reel(val first: String, val second: String?, val offset: Float)

    fun reel(age: Float, column: Int, icons: List<String>, result: String): Reel {
        require(column in 0..2 && icons.isNotEmpty())
        val stop = FIRST_STOP + column * STOP_INTERVAL
        if (age >= stop) return Reel(result, null, 0f)
        val progress = (age / stop).coerceIn(0f, 1f)
        val remaining = 1f - progress
        val steps = (stop * 6f).toInt() + column * 2
        val position = steps * (1f - remaining * remaining * remaining)
        val index = floor(position).toInt()
        fun icon(at: Int) = if (at >= steps) result else icons[(at + column * 2) % icons.size]
        return Reel(icon(index), icon(index + 1), position - index)
    }
}
