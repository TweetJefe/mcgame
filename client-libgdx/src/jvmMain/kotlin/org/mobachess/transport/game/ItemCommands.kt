package org.mobachess.transport.game

object ItemCommands {
    fun query(pieceId: Int, slot: Int): Map<String, Any> {
        require(pieceId > 0 && slot in 0..2)
        return mapOf("piece_id" to pieceId, "slot" to slot)
    }
    fun use(pieceId: Int, slot: Int, target: org.mobachess.match.state.OnlineSquare?): Map<String, Any> =
        query(pieceId, slot) + (target?.let { mapOf("target" to mapOf("row" to it.row, "column" to it.column)) } ?: emptyMap())

    fun destroySight(pieceId: Int, target: org.mobachess.match.state.OnlineSquare): Map<String, Any> {
        require(pieceId > 0 && target.row in 0..7 && target.column in 0..7)
        return mapOf("piece_id" to pieceId, "target" to mapOf("row" to target.row, "column" to target.column))
    }

    fun buy(pieceId: Int, itemId: String): Map<String, Any> {
        require(pieceId > 0 && itemId.isNotBlank() && itemId.length <= 64)
        return mapOf("piece_id" to pieceId, "item_id" to itemId)
    }
}
