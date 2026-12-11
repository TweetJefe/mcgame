package org.mobachess.presentation.animation

/** Начало эффекта проигрывается один раз, далее остаётся читаемый цикл статуса. */
enum class FigureStatusAnimation(val path: String, private val loopStart: Int, private val loopEnd: Int, fileName: String = "${path}_animation.png") {
    STUNNED("stunned", 3, 15), BLIND("blind", 3, 8), SILENCED("silenced", 0, 15),
    KINGS_IMMUNITY("kings_immunity", 0, 15, "kings_immunity_aniamtion.png"),
    ULTIMATE_READY("ultimate_ready", 0, 15, "ginseng's_root_ult_ready_animation.png");

    val assetPath = "art/environments/env_animations/$fileName"
    fun sample(age: Float): SpriteFrameSample {
        val position = age.coerceAtLeast(0f) * 11f
        val frame = position.toInt()
        fun index(value: Int) = if (value < loopStart) value else loopStart + (value-loopStart) % (loopEnd-loopStart+1)
        return SpriteFrameSample(index(frame), index(frame+1), position-frame)
    }
    companion object {
        fun active(stunned: Boolean, blind: Boolean, silenced: Boolean, magicImmune: Boolean = false, ultimateReady: Boolean = false): Set<FigureStatusAnimation> = buildSet {
            if (stunned) add(STUNNED)
            if (blind) add(BLIND)
            if (silenced) add(SILENCED)
            if (magicImmune) add(KINGS_IMMUNITY)
            if (ultimateReady) add(ULTIMATE_READY)
        }
    }
}

/** Снимки не перезапускают эффект; новый статус и новая партия начинают его заново. */
class FigureStatusTimeline {
    private var owner: Any? = null
    private val ages = mutableMapOf<Pair<Long, FigureStatusAnimation>, Float>()
    fun update(owner: Any, active: Map<Long, Set<FigureStatusAnimation>>, delta: Float) {
        if (this.owner != owner) { ages.clear(); this.owner = owner }
        val keys = active.flatMap { (id, statuses) -> statuses.map { id to it } }.toSet()
        ages.keys.retainAll(keys)
        keys.forEach { key -> ages[key] = ages[key]?.plus(delta.coerceAtLeast(0f)) ?: 0f }
    }
    fun age(id: Long, status: FigureStatusAnimation): Float? = ages[id to status]
}
