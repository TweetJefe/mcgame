package org.mobachess.match.state

import com.badlogic.gdx.utils.JsonValue
import java.util.Collections

data class OnlineItemCatalogEntry(val itemId: String, val name: String, val price: Int, val targeted: Boolean)
data class OnlineBoardItem(val owner: OnlineSide, val square: OnlineSquare, val expiresOnTurn: Long, val revealedBySight: Boolean = false)
data class OnlineItemOffer(val pieceId: Int, val items: List<String>, val saleGold: Int, val canTake: Boolean)
data class OnlineInventory(val pieceId: Int, val slots: List<String?>)

/** Инвентари фигур, доступные получателю по серверным правилам видимости. */
data class OnlineItems(
    val catalog: List<OnlineItemCatalogEntry> = emptyList(),
    val inventories: List<OnlineInventory> = emptyList(),
    val branchStock: Int = 0,
    val purchaseUsed: Boolean = false,
    val itemUseUsed: Boolean = false,
    val branches: List<OnlineBoardItem> = emptyList(),
    val sights: List<OnlineBoardItem> = emptyList(),
    val pocketWarriorStock: Int = 3,
    val piratesSightStock: Int = 3,
    val heroShopOnly: Boolean = true,
    val offer: OnlineItemOffer? = null
) {
    fun inventory(pieceId: Int): OnlineInventory? = inventories.firstOrNull { it.pieceId == pieceId }

    companion object {
        fun decode(value: JsonValue?): OnlineItems {
            if (value == null || value.isNull) return OnlineItems()
            val catalog = value.get("catalog")?.map {
                OnlineItemCatalogEntry(it.getString("item_id"), it.getString("name"), it.getInt("price"), it.getBoolean("targeted"))
                    .also { item -> require(item.itemId.isNotBlank() && item.price >= 0) }
            } ?: emptyList()
            val inventories = value.get("inventories")?.map { entry ->
                val slots = entry.get("slots").map { slot ->
                    require(slot.isNull || slot.isString) { "Inventory slot must be an item ID or null" }
                    if (slot.isNull) null else slot.asString()
                }
                require(slots.size == 3) { "Inventory must contain three slots" }
                // List.copyOf rejects null, but an empty slot is explicitly JSON null.
                OnlineInventory(entry.getInt("piece_id"), Collections.unmodifiableList(ArrayList(slots)))
                    .also { require(it.pieceId > 0) }
            } ?: emptyList()
            fun boardItems(key: String) = java.util.List.copyOf(value.get(key)?.map { item ->
                val square = item.get("position")
                val row = square.getInt("row"); val column = square.getInt("column")
                val expires = item.getLong("expires_on_turn")
                require(row in 0..7 && column in 0..7 && expires > 0)
                OnlineBoardItem(OnlineSide.valueOf(item.getString("owner")), OnlineSquare(row, column), expires, item.getBoolean("revealed_by_sight", false))
            } ?: emptyList())
            val offer = value.get("offer")?.takeUnless { it.isNull }?.let { raw ->
                val ids = raw.get("items").map { it.asString() }
                require(ids.size == 3 && ids.distinct().size == 3 && ids.all { id -> catalog.any { it.itemId == id } })
                OnlineItemOffer(raw.getInt("piece_id"), java.util.List.copyOf(ids), raw.getInt("sale_gold"), raw.getBoolean("can_take"))
                    .also { require(it.pieceId > 0 && it.saleGold > 0) }
            }
            val stock = value.getInt("branch_stock", 0)
            require(stock >= 0)
            val warriorStock = value.getInt("pocket_warrior_stock", 3)
            require(warriorStock in 0..3)
            val sightStock = value.getInt("pirates_sight_stock", 3)
            require(sightStock in 0..3)
            return OnlineItems(java.util.List.copyOf(catalog), java.util.List.copyOf(inventories), stock,
                value.getBoolean("purchase_used", false), value.getBoolean("item_use_used", false), boardItems("branches"), boardItems("sights"), warriorStock, sightStock,
                value.getBoolean("hero_shop_only", true), offer)
        }
    }
}
