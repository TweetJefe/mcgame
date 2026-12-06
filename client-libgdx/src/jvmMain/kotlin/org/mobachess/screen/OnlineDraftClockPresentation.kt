package org.mobachess.screen

import org.mobachess.match.state.OnlineDraftClocks
import org.mobachess.match.state.OnlineSide

/** Представляет серверные часы; не определяет законность выбора и не запускает автопик. */
data class OnlineDraftClockPresentation(val label: String, val seconds: Long?) {
    val waitingForAutomaticChoice: Boolean get() = seconds == null

    companion object {
        fun from(clocks: OnlineDraftClocks, activeSide: OnlineSide?): OnlineDraftClockPresentation {
            if (clocks.actionMs > 0) return OnlineDraftClockPresentation("На действие", seconds(clocks.actionMs))
            val reserve = activeSide?.let { clocks.reserveMs[it] } ?: 0L
            if (reserve > 0) return OnlineDraftClockPresentation("Запас", seconds(reserve))
            return OnlineDraftClockPresentation("Ожидаем автоматического выбора", null)
        }
        private fun seconds(ms: Long): Long = ms / 1000 + if (ms % 1000 > 0) 1 else 0
    }
}
