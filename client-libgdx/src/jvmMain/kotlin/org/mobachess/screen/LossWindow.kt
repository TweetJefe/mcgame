package org.mobachess.screen

import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.actions.Actions
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.Scaling
import game.heroes.HeroType
import model.FigureColor
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.HeroCatalog
import org.mobachess.presentation.LostPiece

internal class LossWindow(private val assets: GameAssets, private val frames: LossFrames) : Table() {
    private val catalog by lazy { HeroCatalog() }
    private val panel = Table()
    private val columns = Table()
    private val notice = assets.lossLabel("Показаны потери с момента подключения", .72f, "FFD187")
    private var pieces = emptyList<LostPiece>()
    var viewer: FigureColor? = null
        private set

    init {
        name = "loss-window"
        isVisible = false
        setFillParent(true)
        touchable = Touchable.enabled
        background = assets.fill("100803D9")
        addListener(object : InputListener() {
            override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int) = true
        })
        addListener(object : ClickListener() {
            override fun clicked(event: InputEvent, x: Float, y: Float) {
                if (event.target === this@LossWindow) close()
            }
        })
        panel.setTransform(true)
        panel.touchable = Touchable.enabled
        panel.background = frames.outer
        val content = Table().apply {
            val title = Table().apply {
                add().size(54f)
                add(rule()).width(260f).height(1f)
                add(assets.lossLabel("Потери в партии", 1.8f)).expandX()
                add(rule()).width(260f).height(1f)
                add(closeButton("×", "loss-close")).size(54f)
            }
            add(title).growX().height(100f).pad(0f, 35f, 0f, 35f).row()
            add(this@LossWindow.columns).grow().pad(0f, 36f, 0f, 36f).row()
            add(closeButton("Вернуться к доске", "loss-return")).size(292f, 55f).pad(16f).row()
            add(notice).height(20f).padBottom(4f)
        }
        panel.add(content).grow().pad(3f)
        add(panel).size(1440f, 816f)
    }

    private fun rule() = Image(assets.fill("B48143"))

    private fun closeButton(text: String, id: String) = Button(Button.ButtonStyle().apply {
        up = if (id == "loss-close") frames.circle else frames.button
        over = frames.hover
        down = frames.counter
    }).apply {
        name = id
        add(assets.lossLabel(text, if (text == "×") 1.4f else .94f))
        addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent, actor: Actor) = close()
        })
    }

    fun open() {
        stage.keyboardFocus = null
        stage.scrollFocus = null
        isVisible = true
        toFront()
        rebuild()
        panel.clearActions()
        panel.setOrigin(165f, 410f)
        panel.setScale(.12f)
        panel.addAction(Actions.scaleTo(1f, 1f, .26f, Interpolation.pow3Out))
    }

    fun close() {
        stage.scrollFocus = null
        isVisible = false
    }

    fun refresh(next: List<LostPiece>, side: FigureColor?, partial: Boolean) {
        if (next == pieces && side == viewer && notice.isVisible == partial) return
        pieces = next
        viewer = side
        notice.isVisible = partial
        if (isVisible) rebuild()
    }

    private fun rebuild() {
        columns.clearChildren()
        val left = viewer ?: FigureColor.WHITE
        val right = if (left == FigureColor.WHITE) FigureColor.BLACK else FigureColor.WHITE
        columns.add(column(left, if (viewer == null) "Потери белых" else "Ваши потери")).grow().uniformX().padRight(13f)
        columns.add(column(right, if (viewer == null) "Потери чёрных" else "Потери соперника")).grow().uniformX().padLeft(13f)
    }

    private fun column(side: FigureColor, title: String): Table {
        val lost = pieces.filter { it.side == side }
        val header = Table().apply {
            add(Image(assets.regularSprite("pawn", side)).apply { setScaling(Scaling.fit) }).size(44f, 52f)
            add(assets.lossLabel(title, 1.18f)).pad(14f)
            add(assets.lossLabel(lost.size.toString(), 1.1f, "FFD576").apply {
                name = "loss-count-" + side.name
                style.background = frames.circle
            }).size(54f)
        }
        val ordinary = lost.filter { it.hero == HeroType.NONE }.groupBy { it.body to it.pocketWarrior }
        val heroes = lost.filter { it.hero != HeroType.NONE }
        val body = Table().apply {
            background = if (side == FigureColor.WHITE) frames.white else frames.black
            add(header).growX().height(90f).row()
            if (lost.isEmpty()) {
                add(assets.lossLabel(if (notice.isVisible) "Нет данных о потерях" else "Нет потерь", 1f)).expand().padBottom(80f)
            } else {
                add(section("ОБЫЧНЫЕ ФИГУРЫ")).growX().height(36f).row()
                val row = Table()
                ordinary.values.sortedBy { bodyNames.keys.indexOf(it.first().body) }.forEach {
                    row.add(card(it.first(), it.size, minOf(184f, 604f / ordinary.size), 108f)).expandX()
                }
                if (ordinary.isEmpty()) row.add(assets.lossLabel("Нет потерь", .8f))
                add(row).width(624f).height(158f).row()
                add(section("ГЕРОИ")).growX().height(36f).row()
                add(heroGrid(heroes)).width(624f).height(232f).expandY()
            }
        }
        return body
    }

    private fun section(title: String) = Table().apply {
        add(rule()).height(1f).growX().padLeft(20f)
        add(assets.lossLabel(title, .68f, "DFB373")).pad(0f, 16f, 0f, 16f)
        add(rule()).height(1f).growX().padRight(20f)
    }

    private fun heroGrid(heroes: List<LostPiece>): Actor {
        if (heroes.isEmpty()) return assets.lossLabel("Нет потерь", .8f)
        val grid = Table()
        val compact = heroes.size > 4
        val perRow = if (compact) 5 else heroes.size
        heroes.forEachIndexed { index, piece ->
            if (index > 0 && index % perRow == 0) grid.row()
            val width = minOf(260f, 614f / perRow)
            grid.add(card(piece, 1, width, if (compact) 66f else 143f)).width(width)
        }
        if (heroes.size <= 10) return grid
        return ScrollPane(grid).apply {
            setScrollingDisabled(true, false)
            addListener(object : InputListener() {
                override fun enter(event: InputEvent, x: Float, y: Float, pointer: Int, fromActor: Actor?) {
                    stage.scrollFocus = this@apply
                }
            })
        }
    }

    private fun card(piece: LostPiece, count: Int, w: Float, h: Float) = Table().apply {
        val hero = piece.hero != HeroType.NONE
        val sprite = assets.sprite(piece.hero, piece.body, piece.side, piece.pocketWarrior)
        val image = Table()
        image.add(Image(sprite).apply { setScaling(Scaling.fit) }).size(w - 12f, h)
        if (!hero) {
            val badge = assets.lossLabel("×" + count, .7f, "FFD582")
            badge.style.background = frames.badge
            badge.setBounds(w * .5f + 2f, 2f, 39f, 28f)
            image.addActor(badge)
        }
        add(image).size(w, h).row()
        if (hero) {
            val display = piece.heroName ?: catalog.rules.definitions().firstOrNull { it.type() == piece.hero }
                ?.displayName()?.removeSuffix("-" + bodyNames[piece.body])
                ?: piece.hero.name.lowercase().replaceFirstChar { it.uppercase() }
            add(assets.lossLabel(display, if (w < 150f) .6f else .84f, "FFD585").apply { setEllipsis(true) }).width(w).row()
        }
        val body = if (piece.pocketWarrior) "Воин" else bodyNames[piece.body] ?: piece.body
        add(assets.lossLabel(body, if (hero) .59f else .79f)).width(w)
    }

    private companion object {
        val bodyNames = mapOf("PAWN" to "Пешка", "KNIGHT" to "Конь", "BISHOP" to "Слон",
            "ROOK" to "Ладья", "QUEEN" to "Ферзь", "KING" to "Король")
    }
}
