package org.mobachess.assets

object MenuArt {
    const val BACKGROUND = "art/ui/main_menu/Main_menu_4k.png"
    private const val ROOT = "art/ui/main_menu/buttons/"
    val buttons = linkedMapOf("play" to "${ROOT}play.png", "heroes" to "${ROOT}Heroes.png",
        "sandbox" to "${ROOT}sandbox_button.png", "settings" to "${ROOT}settings.png", "about" to "${ROOT}About.png")
    val paths: List<String> = listOf(BACKGROUND) + buttons.values
}
