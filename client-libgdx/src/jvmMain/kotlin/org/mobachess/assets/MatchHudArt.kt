package org.mobachess.assets

object MatchHudArt {
    const val CAPTURE_BAG = "art/environments/default/hud/capture_bag/bag.png"
    const val SHOP = "art/environments/default/hud/icons/shop.png"
    const val GOLD = "art/environments/default/hud/icons/gold.png"
    const val MONEY_SLOT = "art/environments/default/hud/icons/money_slot.png"
    val paths = listOf(SHOP, GOLD, MONEY_SLOT, HudDigitsArt.PATH, SkillKeyArt.PATH)
}

internal object TurnClockArt {
    private const val ROOT = "art/environments/default/hud/turn_clock/"
    const val BODY = ROOT + "clock_body.png"
    const val WHITE = ROOT + "button_white.png"
    const val BLACK = ROOT + "button_black.png"
    const val SOCKET_LIGHT = ROOT + "button_glow.png"
    const val DIAL_LIGHT = ROOT + "dial_glow.png"
    const val END_TURN = ROOT + "end_turn_ru.png"
    const val END_LIGHT = ROOT + "end_turn_glow.png"
    val paths = listOf(BODY, WHITE, BLACK, SOCKET_LIGHT, DIAL_LIGHT, END_TURN, END_LIGHT)
}
