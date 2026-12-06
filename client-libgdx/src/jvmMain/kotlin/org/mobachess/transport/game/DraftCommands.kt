package org.mobachess.transport.game

import org.mobachess.match.state.OnlineSquare

/** Только формирование wire payload. Законность и переход очереди остаются на сервере. */
object DraftCommands {
    fun hero(heroId: String): Map<String, Any> = mapOf("hero_id" to heroId)
    fun placement(heroId: String, square: OnlineSquare): Map<String, Any> =
        mapOf("hero_id" to heroId, "square" to mapOf("row" to square.row, "column" to square.column))
}
