package org.mobachess.presentation

import model.Position

data class PreparationDrop(val heroId: String, val square: Position)

/** Удержание не меняет расстановку. Команда появляется только после допустимого отпускания. */
class PreparationDragState {
    var heroId: String? = null; private set
    var x = 0f; private set
    var y = 0f; private set
    var targets: Set<Position> = emptySet(); private set
    private var pointer = -1

    fun begin(hero: String, pointer: Int, x: Float, y: Float, targets: Set<Position>): Boolean {
        if (heroId != null || targets.isEmpty()) return false
        this.heroId = hero; this.pointer = pointer; this.x = x; this.y = y
        this.targets = targets.toSet()
        return true
    }

    fun move(pointer: Int, x: Float, y: Float) {
        if (heroId == null || this.pointer != pointer) return
        this.x = x; this.y = y
    }

    fun refreshTargets(targets: Set<Position>) { if (heroId != null) this.targets = targets.toSet() }

    fun release(pointer: Int, square: Position?, allowed: Set<Position>, enabled: Boolean): PreparationDrop? {
        if (heroId == null || this.pointer != pointer) return null
        val result = if (enabled && square != null && square in allowed) PreparationDrop(heroId!!, square) else null
        cancel()
        return result
    }

    fun cancel() { heroId = null; pointer = -1; targets = emptySet() }
}
