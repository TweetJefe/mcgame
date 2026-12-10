package org.mobachess.screen

import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.Tooltip
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.utils.Disposable
import game.heroes.HeroType
import model.FigureColor
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.assets.setUiFontScale
import org.mobachess.presentation.PreparationDragState
import org.mobachess.render.BoardFigureLayout
import org.mobachess.render.BoardGeometry
import org.mobachess.render.PieceShadowRenderer
import org.mobachess.render.Point

data class PreparationHero(val id: String, val title: String, val role: String)
data class PreparationAssignment(val heroId: String, val side: FigureColor, val square: Position)
data class PreparationBoardState(val side: FigureColor, val heroes: List<PreparationHero>,
                                 val assignments: List<PreparationAssignment>, val enabled: Boolean)

/** Общий вид подготовки: лишь передаёт намерения, все допустимые клетки сообщает сессия. */
class PreparationBoardView(
    private val assets: GameAssets, private val skin: Skin,
    private val enabled: () -> Boolean,
    private val targets: (String) -> Set<Position>,
    private val select: (String) -> Unit,
    private val place: (String, Position) -> Boolean,
    private val clear: (String) -> Boolean,
    back: () -> Unit,
    private val changeSide: ((FigureColor) -> Unit)? = null,
    private val heroPrefix: String = "placement-",
    private val cellPrefix: String = "cell-",
    backLabel: String = "В меню", reconnect: (() -> Unit)? = null
) : Group(), Disposable {
    val geometry = BoardGeometry()
    val drag = PreparationDragState()
    private var state = PreparationBoardState(FigureColor.WHITE, emptyList(), emptyList(), false)
    private val hitLayer = Group()
    private val cellButtons = mutableMapOf<Position, Button>()
    private val heroButtons = mutableMapOf<String, Button>()
    private val title = Label("РАССТАНОВКА ГЕРОЕВ", skin)
    private val clock = Label("", skin)
    private val owner = Label("", skin)
    private val notice = Label("", skin, "small")
    private val instruction = Label("Зажмите героя ЛКМ и перетащите на подсвеченную клетку", skin, "small")
    private val reserveArea = Rectangle(135f, 165f, 255f, 490f)
    private val reservePositions = listOf(228f to 500f, 330f to 465f, 190f to 350f, 305f to 315f, 195f to 190f)
    private val shadows = PieceShadowRenderer()
    private val clearButton = TextButton("Вернуть в запас", skin)
    private var selectedHero: String? = null
    private var grabU = .5f
    private var grabV = .5f
    private var heldWidth = 0f
    private var heldHeight = 0f
    private val vertices = FloatArray(20)
    private val sides = mutableMapOf<FigureColor, TextButton>()

    init {
        setSize(1600f, 900f)
        name = "preparation-board"
        addActor(object : Actor() {
            init { setSize(1600f, 900f) }
            override fun draw(batch: Batch, parentAlpha: Float) { drawRoom(batch) }
        })
        addActor(hitLayer)
        fun position(actor: Actor, x: Float, y: Float, w: Float, h: Float) {
            actor.setBounds(x, y, w, h); addActor(actor)
        }
        position(title, 515f, 860f, 600f, 32f)
        position(clock, 1300f, 830f, 280f, 50f)
        position(owner, 42f, 785f, 270f, 40f)
        position(notice.apply { setWrap(true) }, 1300f, 470f, 250f, 300f)
        position(instruction.apply { setWrap(true) }, 410f, 30f, 810f, 45f)
        val menu = TextButton(backLabel, skin).apply {
            name = "preparation-back"
            label.setUiFontScale(.8f)
            addListener(object : ChangeListener() {
                override fun changed(event: ChangeEvent?, actor: Actor?) { cancelDrag(); back() }
            })
        }
        position(menu, 42f, 840f, 220f, 44f)
        if (changeSide != null) listOf(FigureColor.WHITE, FigureColor.BLACK).forEachIndexed { index, side ->
            val button = TextButton(if (side == FigureColor.WHITE) "Белые" else "Чёрные", skin).apply {
                name = "side-${side.name}"
                setProgrammaticChangeEvents(false)
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: Actor?) { cancelDrag(); selectedHero = null; changeSide(side) }
                })
            }
            sides[side] = button
            position(button, 42f + index * 138f, 729f, 130f, 42f)
        }
        clearButton.name = if (heroPrefix.startsWith("online")) "online-clear-placement" else "clear-placement"
        clearButton.label.setUiFontScale(.8f)
        clearButton.addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) {
                if (!clearButton.isDisabled) selectedHero?.let { hero -> cancelDrag(); clear(hero) }
            }
        })
        position(clearButton, 1300f, 175f, 250f, 48f)
        reconnect?.let { action ->
            position(TextButton("Переподключиться", skin).apply {
                name = "preparation-reconnect"; label.setUiFontScale(.75f)
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: Actor?) { cancelDrag(); action() }
                })
            }, 1300f, 235f, 250f, 44f)
        }

        isVisible = false
    }

    fun clock(seconds: Long) { clock.setText("Подготовка: $seconds с") }
    fun notice(text: String) { notice.setText(text) }

    fun present(value: PreparationBoardState) {
        val visible = value.copy(heroes = value.heroes.toList(),
            assignments = value.assignments.filter { it.side == value.side })
        if (visible == state) return
        val held = drag.heroId
        val sourceChanged = held != null && visible.assignments.firstOrNull { it.heroId == held && it.side == value.side } !=
            state.assignments.firstOrNull { it.heroId == held && it.side == state.side }
        if (value.side != state.side || sourceChanged || !value.enabled ||
            held != null && value.heroes.none { it.id == held }) cancelDrag()
        state = visible
        geometry.flipped = value.side == FigureColor.BLACK
        if (value.heroes.none { it.id == selectedHero }) selectedHero = null
        owner.setText(if (value.side == FigureColor.WHITE) "Расставляют белые" else "Расставляют чёрные")
        sides.forEach { (side, button) -> button.isChecked = side == value.side }
        if (drag.heroId == null) rebuildHits()
        updateClearButton()
    }

    fun cancelDrag() { drag.cancel() }

    override fun dispose() { cancelDrag(); shadows.dispose() }

    override fun act(delta: Float) {
        super.act(delta)
        if (drag.heroId != null) {
            if (!state.enabled || !enabled()) cancelDrag()
            else drag.refreshTargets(targets(drag.heroId!!))
        }
        updateClearButton()
    }

    private fun updateClearButton() {
        val interactive = state.enabled && enabled()
        val allowed = if (interactive) selectedHero?.let(targets).orEmpty() else emptySet()
        cellButtons.forEach { (square, button) -> button.isDisabled = square !in allowed }
        heroButtons.values.forEach { it.isDisabled = !interactive }
        clearButton.isDisabled = !interactive ||
            state.assignments.none { it.heroId == selectedHero && it.side == state.side }
    }

    private fun region(heroId: String, side: FigureColor = state.side): TextureRegion? =
        HeroType.entries.firstOrNull { it.name == heroId }?.let { assets.heroSprite(it, side) }
    private fun body(row: Int, column: Int): String = if (row == 1 || row == 6) "pawn" else
        listOf("rook", "knight", "bishop", "queen", "king", "bishop", "knight", "rook")[column]

    private fun boardBounds(region: TextureRegion, square: Position): Rectangle {
        val point = geometry.anchor(square)
        val side = if (square.row < 4) FigureColor.WHITE else FigureColor.BLACK
        val scale = BoardFigureLayout.depth(geometry.display(square).row.toFloat())
        val size = BoardFigureLayout.fit(region.regionWidth, region.regionHeight, scale,
            assets.boardHeightRatio(body(square.row, square.column), side))
        return Rectangle(point.x - size.width * assets.spriteAnchorX(region), point.y, size.width, size.height)
    }

    private fun reserveBounds(hero: PreparationHero, index: Int, region: TextureRegion): Rectangle {
        val (x, y) = reservePositions[index % reservePositions.size]
        val size = BoardFigureLayout.fit(region.regionWidth, region.regionHeight, 1.35f,
            assets.boardHeightRatio(hero.role, state.side))
        return Rectangle(x - size.width * assets.spriteAnchorX(region), y, size.width, size.height)
    }

    private fun rebuildHits() {
        hitLayer.clearChildren()
        cellButtons.clear(); heroButtons.clear()
        for (row in 0..7) for (column in 0..7) {
            val square = Position(row, column)
            val corners = geometry.corners(square)
            val cell = Button(Button.ButtonStyle()).apply {
                name = "$cellPrefix$row-$column"
                setBounds(corners.minOf { it.x }, corners.minOf { it.y },
                    corners.maxOf { it.x } - corners.minOf { it.x }, corners.maxOf { it.y } - corners.minOf { it.y })
                addListener(object : InputListener() {
                    override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int): Boolean =
                        button == Input.Buttons.LEFT && drag.heroId == null && state.enabled && enabled() && selectedHero != null &&
                            geometry.cell(event.stageX, event.stageY) == square && square in targets(selectedHero!!)
                    override fun touchUp(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int) {
                        if (!event.isTouchFocusCancel && geometry.cell(event.stageX, event.stageY) == square)
                            selectedHero?.let { hero -> if (enabled() && square in targets(hero)) submit(hero, square) }
                    }
                })
            }
            cellButtons[square] = cell
            hitLayer.addActor(cell)
        }
        val sources = mutableListOf<Actor>()
        state.heroes.forEachIndexed { index, hero ->
            val sprite = region(hero.id) ?: return@forEachIndexed
            val square = state.assignments.firstOrNull { it.heroId == hero.id && it.side == state.side }?.square
            val bounds = square?.let { boardBounds(sprite, it) } ?: reserveBounds(hero, index, sprite)
            val actor = Button(Button.ButtonStyle()).apply {
                name = "$heroPrefix${hero.id}"
                setBounds(bounds.x, bounds.y, bounds.width, bounds.height)
                addListener(object : InputListener() {
                    override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int): Boolean {
                        if (button != Input.Buttons.LEFT || !state.enabled || !enabled()) return false
                        if (!drag.begin(hero.id, pointer, event.stageX, event.stageY, targets(hero.id))) return false
                        selectedHero = hero.id
                        grabU = x / width; grabV = y / height
                        heldWidth = width * 1.08f; heldHeight = height * 1.08f
                        select(hero.id)
                        return true
                    }
                    override fun touchDragged(event: InputEvent, x: Float, y: Float, pointer: Int) {
                        drag.move(pointer, event.stageX, event.stageY)
                    }
                    override fun touchUp(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int) {
                        if (event.isTouchFocusCancel) { cancelDrag(); return }
                        val held = drag.heroId ?: return
                        val result = drag.release(pointer, geometry.cell(event.stageX, event.stageY), targets(held), state.enabled && enabled())
                        if (drag.heroId != null) return
                        if (result != null) submit(result.heroId, result.square)
                        else if (state.enabled && enabled() && reserveArea.contains(event.stageX, event.stageY) &&
                            state.assignments.any { it.heroId == held && it.side == state.side }) {
                            if (clear(held)) selectedHero = null
                        }
                        rebuildHits()
                    }
                })
                addListener(Tooltip(Label(hero.title, this@PreparationBoardView.skin, "small")))
            }
            heroButtons[hero.id] = actor
            sources.add(actor)
        }
        sources.sortedByDescending { it.y }.forEach(hitLayer::addActor)
        updateClearButton()
    }

    private fun submit(hero: String, square: Position) {
        if (state.assignments.any { it.heroId == hero && it.side == state.side && it.square == square }) return
        if (place(hero, square)) selectedHero = null
    }

    private fun highlight(batch: Batch, square: Position, color: Color) {
        geometry.corners(square).forEachIndexed { index, point ->
            val offset = index * 5
            vertices[offset] = point.x; vertices[offset + 1] = point.y
            vertices[offset + 2] = color.toFloatBits(); vertices[offset + 3] = 0f; vertices[offset + 4] = 0f
        }
        batch.draw(assets.pixel, vertices, 0, vertices.size)
    }

    private fun drawRoom(batch: Batch) {
        val previous = batch.packedColor
        try {
            batch.color = Color.WHITE
            batch.draw(assets.texture(assets.matchBackgroundPath), 0f, 0f, 1600f, 900f)
            batch.draw(assets.texture(assets.boardPath), geometry.x, geometry.y, geometry.width, geometry.height)
            drag.targets.forEach { highlight(batch, it, Color(.35f, .95f, .64f, .32f)) }
            geometry.cell(drag.x, drag.y)?.takeIf { it in drag.targets }?.let { highlight(batch, it, Color(1f, .8f, .3f, .4f)) }
            batch.setColor(.07f, .09f, .12f, .68f)
            batch.draw(assets.pixel, 400f, 22f, 830f, 65f)
            batch.draw(assets.pixel, 1290f, 445f, 280f, 365f)
            batch.draw(assets.pixel, 1290f, 825f, 280f, 60f)
            batch.draw(assets.pixel, 400f, 855f, 830f, 40f)
            batch.color = Color.WHITE
            val assignments = state.assignments.associateBy { it.square }
            for (displayRow in 7 downTo 0) for (column in 0..7) {
                val square = geometry.display(Position(displayRow, column))
                if (square.row !in listOf(0, 1, 6, 7)) continue
                val assigned = assignments[square]
                if (assigned?.heroId == drag.heroId && assigned?.side == state.side) continue
                val color = if (square.row < 4) FigureColor.WHITE else FigureColor.BLACK
                val sprite = assigned?.let { region(it.heroId, it.side) } ?: assets.regularSprite(body(square.row, square.column), color) ?: continue
                val r = boardBounds(sprite, square)
                batch.draw(sprite, r.x, r.y, r.width, r.height)
            }
            state.heroes.forEachIndexed { index, hero ->
                if (hero.id == drag.heroId || state.assignments.any { it.heroId == hero.id && it.side == state.side }) return@forEachIndexed
                val sprite = region(hero.id) ?: return@forEachIndexed
                val r = reserveBounds(hero, index, sprite)
                if (hero.role != "PAWN") {
                    shadows.draw(batch, Point(r.x + r.width * assets.spriteAnchorX(sprite), r.y), r.width, 1.35f)
                }
                batch.draw(sprite, r.x, r.y, r.width, r.height)
            }
            drag.heroId?.let { hero -> region(hero)?.let { sprite ->
                batch.draw(sprite, drag.x - heldWidth * grabU, drag.y - heldHeight * grabV + 5f, heldWidth, heldHeight)
            } }
        } finally { batch.packedColor = previous }
    }
}
