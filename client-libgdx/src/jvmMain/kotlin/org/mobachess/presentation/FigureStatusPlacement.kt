package org.mobachess.presentation

import org.mobachess.presentation.animation.FigureStatusAnimation

/** Отдельное место на корпусе: готовность не перекрывает эффекты на лице и голове. */
object FigureStatusPlacement {
    data class Bounds(val x: Float, val y: Float, val size: Float) {
        fun overlaps(other: Bounds, gap: Float = 0f) =
            kotlin.math.abs(x - other.x) < (size + other.size) / 2f + gap &&
            kotlin.math.abs(y - other.y) < (size + other.size) / 2f + gap
    }

    fun slots(heroId: String?, x: Float, y: Float, width: Float, height: Float, scale: Float,
              active: Set<FigureStatusAnimation>, face: Boolean = true): Map<FigureStatusAnimation, Bounds> {
        val layout = FigureStatusLayout.forModel(heroId)
        val result = linkedMapOf<FigureStatusAnimation, Bounds>()
        active.filter { it != FigureStatusAnimation.ULTIMATE_READY }.forEach { status ->
            if (!face && status !in setOf(FigureStatusAnimation.STUNNED, FigureStatusAnimation.KINGS_IMMUNITY)) return@forEach
            val size = when (status) {
                FigureStatusAnimation.STUNNED -> 53f
                FigureStatusAnimation.BLIND -> 34f
                FigureStatusAnimation.SILENCED -> 24f
                FigureStatusAnimation.KINGS_IMMUNITY -> 32f
                FigureStatusAnimation.ULTIMATE_READY -> 20f
            } * scale
            val cy = y + when (status) {
                FigureStatusAnimation.STUNNED -> height*(layout.eyesY+.15f).coerceAtLeast(.9f)
                FigureStatusAnimation.BLIND -> height*layout.eyesY
                FigureStatusAnimation.SILENCED -> height*layout.mouthY
                FigureStatusAnimation.KINGS_IMMUNITY -> height*.60f
                FigureStatusAnimation.ULTIMATE_READY -> height*.5f
            }
            val cx = if(status==FigureStatusAnimation.KINGS_IMMUNITY) x+width+4f*scale else x+width*layout.faceX
            result[status] = Bounds(cx,cy,size)
        }
        if (face && FigureStatusAnimation.ULTIMATE_READY in active && scale > 0f) {
            for (baseSize in listOf(20f,18f,16f,14f,12f)) {
                val size = minOf(baseSize*scale,width*.5f,height*.25f)
                for (step in 0..64) {
                    val cy = y+height*.5f-step*scale
                    if (cy-size/2f < y+2f*scale) break
                    val candidate = Bounds(x+width/2f,cy,size)
                    if (result.values.none { candidate.overlaps(it,2f*scale) }) {
                        result[FigureStatusAnimation.ULTIMATE_READY] = candidate
                        return result
                    }
                }
            }
        }
        return result
    }
}
