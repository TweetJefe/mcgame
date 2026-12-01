package org.mobachess.presentation.menu

import kotlin.math.exp

enum class MenuPreviewMode { NONE, OPENING, WUKONG }

/** Локальное состояние декоративного предпросмотра, независимое от игровой партии. */
class MenuBoardPreviewState {
    var mode = MenuPreviewMode.NONE
        private set
    var openingOpacity = 0f
        private set
    var heroOpacity = 0f
        private set
    var openingAge = 0f
        private set
    var heroAge = 0f
        private set

    fun select(next: MenuPreviewMode) {
        if (mode == next) return
        mode = next
        when (next) {
            MenuPreviewMode.OPENING -> openingAge = 0f
            MenuPreviewMode.WUKONG -> heroAge = 0f
            MenuPreviewMode.NONE -> Unit
        }
    }

    fun update(delta: Float) {
        val time = delta.coerceIn(0f, .1f)
        val blend = 1f - exp(-time * 12f)
        openingOpacity += ((if (mode == MenuPreviewMode.OPENING) 1f else 0f) - openingOpacity) * blend
        heroOpacity += ((if (mode == MenuPreviewMode.WUKONG) 1f else 0f) - heroOpacity) * blend
        openingAge += time
        heroAge += time
    }
}
