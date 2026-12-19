package org.mobachess.presentation.help

data class ItemGuideEntry(val itemId: String, val name: String, val price: Int, val description: String)

/** Справка предметов не задаёт цены покупки и не расширяет серверный каталог. */
object ItemGuide {
    val entries = listOf(
        ItemGuideEntry("POCKET_WARRIOR", "Pocket Warrior", 5,
            "Призывает пешку на свободную соседнюю клетку своей половины доски. Для белых это горизонтали 1–4, для чёрных — 5–8. Пешка ходит со следующего хода. За её взятие соперник получает 2 золота. Запас — 3 на игрока за матч."),
        ItemGuideEntry("KINGS_IMMUNITY", "King's Immunity", 9,
            "Владелец становится неуязвимым для магии на 2 хода."),
        ItemGuideEntry("LOST_TELESCOPE", "Lost Telescope", 5,
            "Увеличивает дальность применения заклинаний владельца на 1."),
        ItemGuideEntry("PIRATES_SIGHT", "Pirate's Sight", 3,
            "Ставится на клетку, не занимая её. В радиусе 3 раскрывает невидимость. Сам тоже имеет невидимость. Стоит 4 собственных хода, после чего пропадает. Его можно срубить. Запас магазина — 3 предмета на игрока за матч."),
        ItemGuideEntry("MANNEQUIN", "Mannequin", 5,
            "Владелец ставит манекен в радиусе 1 вокруг себя. Если не срубить манекен в течение 4 ходов, то на 5-й ход он превращается в союзного коня."),
        ItemGuideEntry("WITHERED_BRANCH", "Withered Branch", 2,
            "Ставится на клетку и является препятствием. Нельзя срубить или обойти. Пропадает на следующем ходу. Количество ограничено: 3 штуки."),
        ItemGuideEntry("GINSENGS_ROOT", "Ginseng's Blessing", 7,
            "Добавляет владельцу 1 взятие в счётчик ульты, до её полной стоимости. При полном счётчике предмет не расходуется.")
    )

    fun entry(itemId: String?): ItemGuideEntry? = entries.firstOrNull {
        it.itemId == itemId || (itemId == "GINSENGS_BLESSING" && it.itemId == "GINSENGS_ROOT")
    }
}
