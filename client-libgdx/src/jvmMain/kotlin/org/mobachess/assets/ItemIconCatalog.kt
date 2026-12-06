package org.mobachess.assets

internal object ItemIconCatalog {
    val files = setOf(
        "WITHERED_BRANCH",
        "GINSENGS_ROOT",
        "PIRATES_SIGHT",
        "LOST_TELESCOPE",
        "KINGS_IMMUNITY",
        "POCKET_WARRIOR",
    ).associateWith { "art/items/${it.lowercase()}.png" }
}
