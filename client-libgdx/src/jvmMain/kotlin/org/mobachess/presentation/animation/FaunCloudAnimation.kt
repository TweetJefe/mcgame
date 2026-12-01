package org.mobachess.presentation.animation

import game.heroes.faun.Cloud
import game.heroes.faun.FaunAbility
import game.history.GameEvent
import game.state.GameSnapshot
import model.Position

object FaunCloudArt {
    const val THROW_PATH = "art/animations/faun/faun_skill_sprite1.png"
    const val CLOUD_PATH = "art/animations/faun/faun_skill_sprite2.png"
    const val FLIGHT_SECONDS = .5f
    const val IMPACT_SECONDS = .22f
    const val CLOUD_START = FLIGHT_SECONDS + .1f
    const val GROW_SECONDS = .35f
    const val OPACITY = .30f
}

data class FaunCloudThrow(val origin: Position, val cloud: Cloud, val age: Float = 0f)

data class FaunCloudPatch(val cloud: Cloud, val age: Float) {
    val growth: Float get() = ((age - FaunCloudArt.CLOUD_START) / FaunCloudArt.GROW_SECONDS).coerceIn(0f, 1f)
    // Состав клеток принадлежит состоянию способности; края доски просто обрезают область.
    val cells: List<Position> get() = (0..7).flatMap { row ->
        (0..7).map { column -> Position(row, column) }.filter(cloud::contains)
    }
}

/** Полёт — одноразовый, облака живут по снимку движка, а не по времени анимации. */
class FaunCloudTimeline {
    private var source: Any? = null
    private var previous: GameSnapshot? = null
    var throws: List<FaunCloudThrow> = emptyList()
        private set
    var patches: List<FaunCloudPatch> = emptyList()
        private set

    fun update(session: Any, state: GameSnapshot, delta: Float) {
        val before = previous
        val matureAge = FaunCloudArt.CLOUD_START + FaunCloudArt.GROW_SECONDS
        if (source !== session || before == null || state.events().size < before.events().size) {
            source = session
            previous = state
            throws = emptyList()
            patches = state.faun().clouds().map { FaunCloudPatch(it, matureAge) }
            return
        }
        val elapsed = delta.coerceAtLeast(0f)
        val ages = patches.associate { it.cloud to it.age + elapsed }.toMutableMap()
        val newThrows = state.events().drop(before.events().size).mapNotNull { event ->
            if (!event.isAbility(FaunAbility.CLOUD)) return@mapNotNull null
            val origin = event.from() ?: return@mapNotNull null
            val cloud = state.faun().clouds().lastOrNull {
                it.sourceId() == event.actorId() && it.center() == event.to() && it.castTurn() == event.turn()
            } ?: return@mapNotNull null
            ages[cloud] = 0f
            FaunCloudThrow(origin, cloud)
        }
        throws = throws.map { it.copy(age = it.age + elapsed) }.filter {
            it.age < FaunCloudArt.FLIGHT_SECONDS + FaunCloudArt.IMPACT_SECONDS && it.cloud in state.faun().clouds()
        } + newThrows
        patches = state.faun().clouds().distinct().map { FaunCloudPatch(it, ages[it] ?: matureAge) }
        previous = state
    }
}
