package org.mobachess.match.state

import com.badlogic.gdx.utils.JsonValue

data class SandboxCatalogEntry(val body: String, val heroId: String?, val title: String)

/** Сервер определяет доступные фигуры; клиент использует каталог только для меню редактора. */
data class ClientSandboxState(val catalog: List<SandboxCatalogEntry>, val unlimited: Boolean) {
    companion object {
        fun decode(value: JsonValue?): ClientSandboxState {
            require(value != null && value.getBoolean("enabled",false)) { "Server sandbox metadata is missing" }
            val catalog = value.get("catalog").map {
                SandboxCatalogEntry(it.getString("body"),it.getString("hero_id",null),it.getString("title"))
            }
            require(catalog.isNotEmpty() && catalog.all { it.body in setOf("PAWN","KNIGHT","BISHOP","ROOK","QUEEN","KING") && it.title.isNotBlank() })
            return ClientSandboxState(java.util.List.copyOf(catalog),value.getBoolean("unlimited",false))
        }
    }
}
