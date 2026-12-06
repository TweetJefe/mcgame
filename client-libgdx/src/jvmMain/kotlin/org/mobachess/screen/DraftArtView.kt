package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.utils.Disposable
import com.badlogic.gdx.utils.Align
import game.heroes.HeroType
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets

data class DraftArtHero(val id: String, val title: String, val role: String,
                        val available: Boolean, val banned: Boolean, val picked: Boolean)
data class DraftArtAction(val index: Int, val heroId: String, val banned: Boolean)

/** Общее представление локального и сетевого драфта, без собственных правил выбора. */
class DraftArtView(private val assets: GameAssets, private val skin: Skin,
                   private val select: (String) -> Unit, confirm: () -> Unit, back: () -> Unit,
                   private val heroPrefix: String = "hero-", confirmName: String = "confirm",
                   reconnect: (() -> Unit)? = null, backLabel: String = "Меню",
                   private val showHelp: ((String) -> Unit)? = null) : Group(), Disposable {
    private val portraits = Group()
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
        place(playerNames.apply { name = "draft-art-opponent-name"; setWrap(true) }, 1110f, 52f, 440f, 55f)
        showHelp?.let { help ->
            val info = TextButton("О герое (ПКМ)", skin).apply {
                name = "draft-hero-help"; label.setUiFontScale(.72f)
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: Actor?) { helpHeroId?.let(help) }
                })
            }
            place(info, 1085f, 842f, 215f, 40f)
        }
        place(title, 205f, 55f, 320f, 35f)
        place(timer.apply { setAlignment(Align.center); setUiFontScale(1.7f) }, 555f, 48f, 120f, 60f)
        place(reserves, 735f, 55f, 345f, 50f)
        place(description.apply { setWrap(true) }, 380f, 812f, if (reconnect == null) 685f else 405f, 75f)
        place(confirmButton, 90f, 817f, 255f, 72f)
        reconnect?.let { action ->
            val retry = TextButton("Переподключиться", skin).apply {
                name = "online-reconnect"; label.setUiFontScale(.72f)
                addListener(object : ChangeListener() {
                    override fun changed(event: ChangeEvent?, actor: Actor?) { action() }
                })
            }
            place(retry, 825f, 842f, 225f, 40f)
        }

        confirmButton.name = confirmName
        confirmButton.setProgrammaticChangeEvents(false)
        confirmButton.addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) { if (!confirmButton.isDisabled) confirm() }
        })
        val menu = TextButton(backLabel, skin).apply { name = "draft-exit"; if (backLabel != "Меню") label.setUiFontScale(.72f) }
        menu.addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) { back() }
        })
        if (backLabel == "Меню") place(menu, 85f, 64f, 105f, 40f)
        else place(menu, 85f, 115f, 205f, 40f)
    }

    fun clocks(heading: String, remaining: String, reserve: String) {
        title.setText(heading); timer.setText(remaining); reserves.setText(reserve)
    }

    fun players(text: String) { playerNames.setText(text) }

    fun notice(note: String) { description.setText(note.ifBlank { descriptionFallback }) }

    fun refresh(heroes: List<DraftArtHero>, actions: List<DraftArtAction>, selected: String?,
                step: Int, ban: Boolean, enabled: Boolean, note: String = "") {
        helpHeroId = selected ?: heroes.firstOrNull()?.id
        portraits.clearChildren()
        DraftArtLayout.roles.forEachIndexed { row, role ->
            val members = heroes.filter { it.role == role }
            members.forEachIndexed { index, hero ->
                val type = HeroType.entries.firstOrNull { it.name == hero.id }
                val region = type?.let(assets::heroPortrait) ?: type?.let(assets::heroSprite)
                val r = DraftArtLayout.gallery(row, index)
                if (region != null) {
                    val portrait = DraftPortraitActor(region, hero.banned, grayShader).apply {
                        setBounds(r.x, r.y, r.width, r.height)
                        name = "$heroPrefix${hero.id}"
                        if (hero.picked || (!hero.available && !hero.banned)) color.a = .35f
                        if (selected == hero.id) color = Color(1f, .84f, .55f, 1f)
                        addListener(object : ClickListener() {
                            override fun clicked(event: InputEvent?, x: Float, y: Float) {
                                if (hero.available) select(hero.id)
                            }
                        })
                    }
                    showHelp?.let { help ->
                        portrait.addListener(object : ClickListener(com.badlogic.gdx.Input.Buttons.RIGHT) {
                            override fun clicked(event: InputEvent?, x: Float, y: Float) { help(hero.id) }
                        })
                    }
                    portrait.addListener(Tooltip(Label(hero.title + if (showHelp != null) "\nПКМ — описание героя" else "", skin, "small")))
                    portraits.addActor(portrait)
                }
            }
        }
        actions.forEach { action ->
            if (action.index !in 0..15) return@forEach
            val type = HeroType.entries.firstOrNull { it.name == action.heroId }
            val region = type?.let(assets::heroPortrait) ?: type?.let(assets::heroSprite)
            region?.let {
                val r = DraftArtLayout.branch(action.index)
                portraits.addActor(DraftPortraitActor(it, action.banned, grayShader, eyeFocus = type?.let(org.mobachess.assets.HeroPortraitCatalog::eyeFocus)).apply {
                    setBounds(r.x, r.y, r.width, r.height)
                })
            }
        }
        val chosen = heroes.firstOrNull { it.id == selected }
        descriptionFallback = chosen?.title ?: "Выберите героя\nСостав: 2 пешки • слон • конь • ладья"
        notice(note)
        confirmButton.showBan(ban)
        confirmButton.isDisabled = !enabled || chosen?.available != true
        title.color = if (step % 2 == 0) Color.valueOf("E5C88B") else Color.WHITE
    }

    override fun dispose() { grayShader.dispose() }
}
