package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.utils.Disposable
import com.badlogic.gdx.utils.Align
import game.heroes.HeroType
import model.FigureColor
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets
import org.mobachess.assets.HeroPortraitCatalog
import org.mobachess.screen.menu.bindCommand
import org.mobachess.assets.DraftTeaserArt

/** На чужом ходу сервер не сообщает допустимые действия, поэтому legal остаётся null. */
data class DraftArtHero(val id: String, val title: String, val role: String,
                        val legal: Boolean?, val banned: Boolean, val pickedBy: FigureColor?) {
    // Право отправить команду меняется и без изменения пула (чужой ход, пауза, ожидание ответа).
    fun style(selected: String?, viewerSide: FigureColor?): DraftPortraitStyle = when {
        banned -> DraftPortraitStyle.BANNED
        pickedBy == (viewerSide ?: FigureColor.WHITE) -> DraftPortraitStyle.ALLY
        pickedBy != null -> DraftPortraitStyle.ENEMY
        legal == false -> DraftPortraitStyle.LOCKED
        legal == true && selected == id -> DraftPortraitStyle.SELECTED
        else -> DraftPortraitStyle.FREE
    }
}

data class DraftArtAction(val index: Int, val heroId: String)

/** Общее представление локального и сетевого драфта, без собственных правил выбора. */
class DraftArtView(private val assets: GameAssets, private val skin: Skin,
                   private val select: (String) -> Unit, confirm: () -> Unit, back: () -> Unit,
                   private val heroPrefix: String = "hero-", confirmName: String = "confirm",
                   reconnect: (() -> Unit)? = null, backLabel: String = "Меню",
                   private val showHelp: ((String) -> Unit)? = null) : Group(), Disposable {
    private val portraits = Group()
    private val whiteLabel = Label("", skin, "small")
    private val blackLabel = Label("", skin, "small")
    private val playerNames = Label("", skin, "small")
    private var helpHeroId: String? = null
    private val title = Label("", skin, "small")
    private val timer = Label("", skin)
    private val reserves = Label("", skin, "small")
    private var descriptionFallback = ""
    private val description = Label("", skin, "small")
    private val confirmButton = DraftActionButton(assets)
    private val grayShader = ShaderProgram(SpriteBatch.createDefaultShader().let { shader ->
        val vertex = shader.vertexShaderSource
        shader.dispose()
        vertex
    }, """
        #ifdef GL_ES
        precision mediump float;
        #endif
        varying vec4 v_color;
        varying vec2 v_texCoords;
        uniform sampler2D u_texture;
        void main() {
            vec4 c = texture2D(u_texture, v_texCoords);
            float gray = dot(c.rgb, vec3(0.299, 0.587, 0.114));
            gl_FragColor = v_color * vec4(vec3(gray), c.a);
        }
    """.trimIndent())

    init {
        check(grayShader.isCompiled) { grayShader.log }
        setSize(1600f, 900f)
        addActor(Image(assets.texture(DraftArtLayout.PATH)).apply { setBounds(0f, 0f, 1600f, 900f) })
        // Пять колонок галереи коней из исходных рам; пустые места остаются частью фона.
        repeat(DraftArtLayout.KNIGHT_SLOTS) { index ->
            val sourceColumn = index.coerceAtMost(3)
            artStrip(this, 212 + sourceColumn * 200, 474, DraftArtLayout.KNIGHT_STRIP_WIDTH, 141,
                DraftArtLayout.rect(DraftArtLayout.knightStripX(index).toFloat(), 474f,
                    DraftArtLayout.KNIGHT_STRIP_WIDTH.toFloat(), 141f)).name = "draft-knight-slot-${index + 1}"
        }
        // Чистый камень из того же фона под изменяемой схемой.
        repeat(10) { tile ->
            artStrip(this, 704, 801, 383, 86, DraftArtLayout.rect(1162f, 76f + tile * 81f, 465f, 81f),
                flipY = tile % 2 == 1)
        }
        addActor(portraits)
        listOf("ПЕШКИ", "СЛОНЫ", "КОНИ", "ЛАДЬИ").forEachIndexed { index, text ->
            val r = DraftArtLayout.rect(54f, 210f + index * 154f, 85f, 30f)
            addActor(Label(text, skin, "small").apply {
                setUiFontScale(1f); setAlignment(Align.center)
                color = Color.valueOf("493225")
                setBounds(r.x, r.y, r.width, r.height)
            })
        }

        fun place(actor: Actor, x: Float, y: Float, w: Float, h: Float) {
            val r = DraftArtLayout.rect(x, y, w, h)
            actor.setBounds(r.x, r.y, r.width, r.height); addActor(actor)
        }
        place(playerNames.apply {
            name = "draft-art-opponent-name"; setAlignment(Align.center); setEllipsis(true)
        }, 1164f, 39f, 460f, 31f)
        place(whiteLabel.apply { setAlignment(Align.center) }, 1170f, 75f, 200f, 24f)
        place(blackLabel.apply { setAlignment(Align.center) }, 1420f, 75f, 200f, 24f)
        showHelp?.let { help ->
            val info = TextButton("О герое (ПКМ)", skin).apply {
                name = "draft-hero-help"; label.setUiFontScale(.72f)
            }.bindCommand { helpHeroId?.let(help) }
            place(info, 657f, 842f, 175f, 40f)
        }
        place(title, 205f, 55f, 320f, 35f)
        place(timer.apply { setAlignment(Align.center); setUiFontScale(1.7f) }, 555f, 48f, 120f, 60f)
        place(reserves, 735f, 55f, 345f, 50f)
        val descriptionWidth = when {
            showHelp != null -> 265f
            reconnect != null -> 445f
            else -> 685f
        }
        place(description.apply { setWrap(true) }, 380f, 812f, descriptionWidth, 75f)
        place(confirmButton, 90f, 817f, 255f, 72f)
        reconnect?.let { action ->
            val retry = TextButton("Переподключиться", skin).apply {
                name = "online-reconnect"; label.setUiFontScale(.72f)
            }.bindCommand(action)
            place(retry, 850f, 842f, 225f, 40f)
        }

        confirmButton.name = confirmName
        confirmButton.bindCommand(confirm)
        val menu = TextButton(backLabel, skin).apply {
            name = "draft-exit"; if (backLabel != "Меню") label.setUiFontScale(.72f)
        }.bindCommand(back)
        if (backLabel == "Меню") place(menu, 85f, 64f, 105f, 40f)
        else place(menu, 85f, 115f, 205f, 40f)
    }

    private fun artStrip(group: Group, x: Int, top: Int, width: Int, height: Int, bounds: Rectangle, flipY: Boolean = false): Image {
        val region = TextureRegion(assets.texture(DraftArtLayout.PATH), x, top, width, height)
        if (flipY) region.flip(false, true)
        return Image(region).apply {
            touchable = Touchable.disabled
            setBounds(bounds.x, bounds.y, bounds.width, bounds.height)
            group.addActor(this)
        }
    }

    private fun drawOrder(order: List<DraftArtStep>, actions: List<DraftArtAction>, current: Int) {
        var top = 108f
        val frames = order.map(DraftArtLayout::branch)
        val totalHeight = frames.sumOf { it.height }.coerceAtLeast(1)
        val scale = minOf(1f, 768f / totalHeight)
        if (frames.isNotEmpty()) {
            val first = frames.first()
            val last = frames.last()
            val start = top + (first.nodeY - first.top) * scale
            val end = top + (totalHeight - last.height + last.nodeY - last.top) * scale
            artStrip(portraits, 1392, 110, 9, 20, DraftArtLayout.rect(1392f, start, 9f, end - start))
        }
        val byIndex = actions.associateBy { it.index }
        order.forEachIndexed { index, step ->
            val branch = frames[index]
            val height = branch.height * scale
            val connectorX = if (step.white) branch.x + branch.width else 1388
            val connectorEnd = if (step.white) 1406 else branch.x
            artStrip(portraits, connectorX, branch.nodeY - 8, connectorEnd - connectorX, 17,
                DraftArtLayout.rect(connectorX.toFloat(), top + (branch.nodeY - 8 - branch.top) * scale,
                    (connectorEnd - connectorX).toFloat(), 17f * scale))
            artStrip(portraits, branch.x, branch.top, branch.width, branch.height,
                DraftArtLayout.rect(branch.x.toFloat(), top, branch.width.toFloat(), height))
            val opening = DraftArtLayout.rect(branch.openingX, top + (branch.openingTop - branch.top) * scale,
                branch.openingWidth, branch.openingHeight * scale)
            val action = byIndex[index]
            val type = action?.let { HeroType.entries.firstOrNull { hero -> hero.name == it.heroId } }
            val region = type?.let(assets::heroPortrait) ?: type?.let(assets::heroSprite)
            val content = if (type != null && region != null) {
                DraftPortraitActor(region, step.ban, grayShader, eyeFocus = HeroPortraitCatalog.eyeFocus(type))
            } else {
                Label(if (step.ban) "БАН" else "ПИК", skin, "small").apply {
                    setUiFontScale(if (step.ban) .67f else .8f)
                    setAlignment(Align.center)
                    color = if (index == current) Color.WHITE else Color.valueOf("C2AE93")
                }
            }
            content.name = "draft-step-${index + 1}"
            content.setBounds(opening.x, opening.y, opening.width, opening.height)
            portraits.addActor(content)
            top += height
        }
    }

    fun clocks(heading: String, remaining: String, reserve: String) {
        title.setText(heading); timer.setText(remaining); reserves.setText(reserve)
    }

    fun players(text: String) { playerNames.setText(text) }

    fun notice(note: String) { description.setText(note.ifBlank { descriptionFallback }) }

    private fun sideLabel(label: Label, side: FigureColor, viewerSide: FigureColor?) {
        val name = if (side == FigureColor.WHITE) "Белые" else "Чёрные"
        val ally = side == (viewerSide ?: FigureColor.WHITE)
        label.setText(when {
            viewerSide == null -> name
            ally -> "Вы • $name"
            else -> "Соперник • $name"
        })
        label.color = if (ally) DraftPortraitStyle.ALLY.accent else DraftPortraitStyle.ENEMY.accent
    }

    fun refresh(heroes: List<DraftArtHero>, order: List<DraftArtStep>, actions: List<DraftArtAction>, selected: String?,
                step: Int, ban: Boolean, enabled: Boolean, note: String = "", viewerSide: FigureColor? = null) {
        sideLabel(whiteLabel, FigureColor.WHITE, viewerSide)
        sideLabel(blackLabel, FigureColor.BLACK, viewerSide)
        helpHeroId = selected ?: heroes.firstOrNull()?.id
        portraits.clearChildren()
        DraftArtLayout.roles.forEachIndexed { row, role ->
            val members = heroes.filter { it.role == role }
            members.forEachIndexed { index, hero ->
                val type = HeroType.entries.firstOrNull { it.name == hero.id }
                val region = type?.let(assets::heroPortrait) ?: type?.let(assets::heroSprite)
                val r = DraftArtLayout.gallery(row, index)
                if (region != null) {
                    val style = hero.style(selected, viewerSide)
                    val frame = if (style == DraftPortraitStyle.FREE) null else DraftPortraitFrame(assets, style)
                    val portrait = DraftPortraitActor(region, hero.banned, grayShader, frame = frame).apply {
                        setBounds(r.x, r.y, r.width, r.height)
                        name = "$heroPrefix${hero.id}"
                        color.set(style.brightness, style.brightness, style.brightness, 1f)
                        addListener(object : ClickListener() {
                            override fun clicked(event: InputEvent?, x: Float, y: Float) {
                                if (enabled && hero.legal == true) select(hero.id)
                            }
                        })
                    }
                    showHelp?.let { help ->
                        portrait.addListener(object : ClickListener(com.badlogic.gdx.Input.Buttons.RIGHT) {
                            override fun clicked(event: InputEvent?, x: Float, y: Float) { help(hero.id) }
                        })
                    }
                    val hint = when (style) {
                        DraftPortraitStyle.ALLY -> if (viewerSide == null) "Выбрали белые" else "Ваш герой"
                        DraftPortraitStyle.ENEMY -> if (viewerSide == null) "Выбрали чёрные" else "Герой соперника"
                        DraftPortraitStyle.BANNED -> "Забанен"
                        DraftPortraitStyle.LOCKED -> if (ban) "После бана не хватит героев этой роли для двух команд"
                            else "Все места этой роли уже заняты"
                        DraftPortraitStyle.FREE, DraftPortraitStyle.SELECTED -> null
                    }
                    val lines = listOfNotNull(hero.title, hint, if (showHelp != null) "ПКМ — описание героя" else null)
                    portrait.addListener(Tooltip(Label(lines.joinToString("\n"), skin, "small")))
                    portraits.addActor(portrait)
                }
            }
            if (role == "KNIGHT" && members.size < DraftArtLayout.KNIGHT_SLOTS &&
                assets.manager.isLoaded(DraftTeaserArt.PATH)) {
                val r = DraftArtLayout.gallery(row, DraftArtLayout.KNIGHT_SLOTS - 1)
                portraits.addActor(DraftTeaserActor(DraftTeaserArt.poster(assets.texture(DraftTeaserArt.PATH))).apply {
                    name = "draft-knight-teaser"
                    setBounds(r.x, r.y, r.width, r.height)
                })
            }
        }
        drawOrder(order, actions, step)
        val chosen = heroes.firstOrNull { it.id == selected }
        descriptionFallback = chosen?.title ?: "Выберите героя\nСостав: 2 пешки • слон • конь • ладья"
        notice(note)
        confirmButton.showBan(ban)
        confirmButton.isDisabled = !enabled || chosen?.legal != true
        title.color = if (step % 2 == 0) Color.valueOf("E5C88B") else Color.WHITE
    }

    override fun dispose() { grayShader.dispose() }
}
