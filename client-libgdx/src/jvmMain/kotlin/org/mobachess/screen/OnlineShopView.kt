package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Scaling
import game.heroes.HeroType
import model.FigureColor
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.OnlineItemCatalogEntry
import org.mobachess.match.state.OnlinePiece
import org.mobachess.match.state.OnlineSide
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.presentation.help.ItemGuide

/** Пока открыт магазин, покупатель привязан к ID фигуры в конкретном матче. */
internal class OnlineShopView(
    private val session: OnlineGameSession,
    private val assets: GameAssets,
    private val skin: Skin,
    private val surface: (String) -> Drawable,
    private val button: (String, String, () -> Unit) -> TextButton,
    dismiss: () -> Unit,
) : Table() {
    private val gold = Color.valueOf("E5C88B")
    private val muted = Color.valueOf("B0B9BE")
    private val wallet = label("").apply { color = gold }
    private val buyer = label("")
    private val portrait = Image().apply { setScaling(Scaling.fit) }
    private val inventory = Table()
    private val offers = Table().top()
    private val notice = label("", small = true)
    private val scroll = ScrollPane(offers, ScrollPane.ScrollPaneStyle()).apply {
        setScrollingDisabled(true, false)
        setFadeScrollBars(false)
    }

    var pieceId: Int? = null
        private set
    private var matchId: String? = null
    private var renderedVersion = -1L
    private var renderedPending = false
    private var renderedError: String? = null
    private var submittedHere = false

    init {
        name = "online-shop"
        setFillParent(true)
        touchable = Touchable.enabled
        background = surface("10171CCE")
        isVisible = false

        val frame = Table().apply { background = surface("232D34"); pad(24f) }
        val header = Table()
        header.add(label("Магазин").apply { setUiFontScale(1.4f) }).left().expandX()
        header.add(wallet).padRight(24f)
        header.add(button("Все предметы", "online-shop-guide") {
            stage?.let { ItemDetailsDialog(assets, skin).show(it) }
        }).size(176f, 42f).padRight(12f)
        header.add(button("Закрыть", "online-shop-close", dismiss)).size(128f, 42f)
        frame.add(header).growX().row()
        frame.add(Table().apply { background = surface("71634A") }).growX().height(2f).padTop(14f).padBottom(14f).row()

        val holder = Table()
        holder.add(portrait).size(52f).padRight(12f)
        holder.add(buyer).left().expandX()
        holder.add(label("Инвентарь", small = true).apply { color = muted }).padRight(12f)
        holder.add(inventory)
        frame.add(holder).growX().padBottom(14f).row()
        frame.add(scroll).width(920f).height(444f).row()
        frame.add(notice).growX().height(25f).padTop(6f)
        add(frame)
    }

    fun open(id: Int) {
        val state = session.state ?: return
        if (!session.connected || state.outcome.finished || state.items.catalog.isEmpty()
            || state.items.inventory(id) == null || state.pieces.none { it.id == id && it.side == state.viewerSide }) return
        pieceId = id
        matchId = state.matchId
        submittedHere = false
        renderedVersion = -1L
        isVisible = true
        toFront()
        scroll.scrollY = 0f
        stage?.scrollFocus = scroll
        refresh()
    }

    fun close() {
        if (stage?.scrollFocus === scroll) stage?.scrollFocus = null
        isVisible = false
        pieceId = null
        matchId = null
    }

    fun refresh() {
        val id = pieceId ?: return
        val state = session.state
        val piece = state?.pieces?.find { it.id == id && it.side == state.viewerSide }
        val slots = state?.items?.inventory(id)?.slots
        if (!session.connected || state == null || state.matchId != matchId || state.outcome.finished
            || piece == null || slots == null || state.items.catalog.isEmpty()) {
            close()
            return
        }
        val error = session.purchaseError.takeIf { submittedHere }
        if (state.version == renderedVersion && renderedPending == session.buyPending && renderedError == error) return
        renderedVersion = state.version
        renderedPending = session.buyPending
        renderedError = error

        val halves = if (state.viewerSide == OnlineSide.WHITE) state.economy.whiteHalves else state.economy.blackHalves
        wallet.setText("Ваше золото  " + formatGold(halves))
        buyer.setText(pieceTitle(piece))
        val hero = HeroType.entries.find { it.name == piece.heroId }
        val side = if (piece.side == OnlineSide.WHITE) FigureColor.WHITE else FigureColor.BLACK
        val sprite = hero?.let(assets::heroPortrait) ?: hero?.let(assets::heroSprite)
            ?: assets.regularSprite(piece.body.lowercase(), side)
        portrait.drawable = sprite?.let(::TextureRegionDrawable)
        inventory.clearChildren()
        slots.forEachIndexed { index, itemId ->
            val title = state.items.catalog.find { it.itemId == itemId }?.name ?: itemId ?: "Свободно"
            val slot = label(title, small = true).apply {
                name = "online-shop-slot-" + index
                setAlignment(Align.center)
                color = if (itemId == null) muted else gold
            }
            val cell = Table().apply {
                background = surface(if (itemId == null) "182128" else "3E3A31")
                itemId?.let { assets.itemImage(it, "online-shop-slot-icon-$index") }?.let { icon ->
                    add(icon).size(36f).padTop(4f).row()
                }
                add(slot).pad(3f, 6f, 4f, 6f)
            }
            inventory.add(cell).minWidth(154f).height(68f).padLeft(5f)
        }

        offers.clearChildren()
        state.items.catalog.forEachIndexed { index, item ->
            val stock = when (item.itemId) {
                "POCKET_WARRIOR" -> state.items.pocketWarriorStock
                "PIRATES_SIGHT" -> state.items.piratesSightStock
                else -> state.items.branchStock
            }
            offers.add(offer(item, id, halves, stock)).size(450f, 208f).pad(4f)
            if (index % 2 == 1) offers.row()
        }
        notice.color = if (error == null) muted else Color.valueOf("FFB2A6")
        notice.setText(when {
            session.buyPending -> "Ожидаем подтверждения покупки…"
            error != null -> purchaseErrorText(error)
            state.activeSide != state.viewerSide -> "Покупка доступна в ваш ход."
            state.items.purchaseUsed -> "Покупка в этом ходу уже использована. Следующая - в ваш следующий ход."
            slots.none { it == null } -> "Все три слота этой фигуры заняты."
            else -> ""
        })
    }

    private fun offer(item: OnlineItemCatalogEntry, id: Int, halves: Int, stock: Int): Table {
        val card = Table().apply {
            background = surface("303C44")
            pad(12f)
        }
        assets.itemImage(item.itemId, "online-shop-icon-${item.itemId}")?.let { icon ->
            card.add(icon).size(94f).padRight(14f)
        }
        val content = Table()
        card.add(content).grow()
        content.add(label(ItemGuide.entry(item.itemId)?.name ?: item.name)).colspan(2).left().row()
        val detail = label(description(item.itemId, stock), small = true).apply {
            setWrap(true)
            color = muted
        }
        content.add(detail).colspan(2).grow().left().row()
        content.add(button("Описание", "online-shop-info-" + item.itemId) {
            stage?.let { ItemDetailsDialog(assets, skin).show(it, item.itemId) }
        }).colspan(2).height(32f).left().padBottom(6f).row()
        content.add(label(item.price.toString() + " зол.", small = true).apply { color = gold }).left().expandX()
        val caption = when {
            item.itemId in setOf("WITHERED_BRANCH", "POCKET_WARRIOR", "PIRATES_SIGHT") && stock == 0 -> "Распродано"
            session.state?.items?.purchaseUsed == true -> "Лимит хода"
            item.price.toLong() * 2 > halves -> "Мало золота"
            else -> "Купить"
        }
        val buy = button(caption, "online-shop-buy-" + item.itemId) {
            if (pieceId == id && session.buyItem(id, item.itemId)) {
                submittedHere = true
                refresh()
            }
        }
        buy.isDisabled = !session.canBuyItem(id, item.itemId)
        content.add(buy).size(132f, 36f).right()
        return card
    }

    private fun label(text: String, small: Boolean = false) = Label(text, skin).apply {
        if (small) setUiFontScale(.82f)
    }

    private fun description(id: String, stock: Int): String = when (id) {
        "PIRATES_SIGHT" -> "Невидимый дозор: раскрывает невидимость в радиусе 3 на 4 хода. Остаток: $stock из 3."
        "WITHERED_BRANCH" -> "Непроходимая преграда до следующего хода. Остаток: $stock из 3."
        "POCKET_WARRIOR" -> "Призывает пешку рядом. Она не ходит в ход призыва. Остаток: $stock из 3."
        else -> ItemGuide.entry(id)?.description.orEmpty()
    }

    private fun pieceTitle(piece: OnlinePiece): String {
        val body = when (piece.body) {
            "KING" -> "Король"
            "QUEEN" -> "Ферзь"
            "ROOK" -> "Ладья"
            "BISHOP" -> "Слон"
            "KNIGHT" -> "Конь"
            "PAWN" -> "Пешка"
            else -> piece.body
        }
        val name = piece.heroName ?: when (piece.heroId) {
            null -> body
            "PUDGE" -> "Ebisu"
            else -> piece.heroId.replace('_', ' ')
        }
        return name + "  ·  " + ('a' + piece.position.column) + (piece.position.row + 1)
    }

    private fun purchaseErrorText(code: String): String = when (code) {
        "INSUFFICIENT_GOLD" -> "Для покупки не хватает золота."
        "PURCHASE_LIMIT_REACHED" -> "В этом ходу вы уже купили предмет."
        "INVENTORY_FULL" -> "Все слоты этой фигуры заняты."
        "OUT_OF_STOCK" -> "Запас предмета исчерпан."
        "WRONG_PLAYER" -> "Покупка доступна в ваш ход."
        "STALE_VERSION" -> "Позиция изменилась. Проверьте инвентарь и повторите покупку."
        else -> "Сервер отклонил покупку (" + code + ")."
    }
}

internal fun formatGold(halves: Int): String =
    if (halves % 2 == 0) (halves / 2).toString() else (halves / 2).toString() + ",5"
