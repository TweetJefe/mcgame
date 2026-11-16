package org.mobachess.presentation.animation

import game.history.GameEvent
import game.state.GameSnapshot

data class ScreenSpritePose(val x: Float, val y: Float, val size: Float, val rotation: Float, val opacity: Float = 1f)

interface ScreenSpriteAnimation {
    val duration: Float
    fun pose(age: Float, width: Float, height: Float): ScreenSpritePose
    fun frameIndex(age: Float, frameCount: Int): Int
    fun frameSample(age: Float, frameCount: Int): SpriteFrameSample {
        val frame = frameIndex(age, frameCount)
        return SpriteFrameSample(frame, frame)
    }
}

fun interface ScreenSpriteAnimationFactory {
    fun create(event: GameEvent): ScreenSpriteAnimation?
}

data class PlayingScreenAnimation(val animation: ScreenSpriteAnimation, val age: Float = 0f)

/** Экранные эффекты следят за подтверждёнными действиями, не вмешиваясь в очередь ходов. */
class ScreenSpriteAnimationTimeline(private val factory: ScreenSpriteAnimationFactory) {
    private var source: Any? = null
    private var observed = 0
    var active: List<PlayingScreenAnimation> = emptyList()
        private set

    fun update(session: Any, state: GameSnapshot, delta: Float) {
        if (source !== session || state.events().size < observed) {
            source = session
            observed = state.events().size
            active = emptyList()
            return
        }
        active = active.map { it.copy(age = it.age + delta.coerceAtLeast(0f)) }
            .filter { it.age < it.animation.duration } + state.events().drop(observed)
            .mapNotNull { factory.create(it)?.let(::PlayingScreenAnimation) }
        observed = state.events().size
    }
}
