package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.actions.Actions
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import game.draft.DraftRole
import game.heroes.HeroType
import org.mobachess.assets.GameAssets
import org.mobachess.assets.MenuFonts
import org.mobachess.presentation.HeroCatalog
import org.mobachess.presentation.HeroGuide
import org.mobachess.screen.menu.MenuDecoration

class HeroesScreen(assets: GameAssets, navigation: ScreenNavigation, private val catalog: HeroCatalog) : SimpleScreen(assets, navigation) {
    private val fonts = MenuFonts()
    private val decoration = MenuDecoration(assets.pixel)
    private val guide = HeroGuide()
    private val detailLayer = Group()
    private val grid = Table().top()
    private val cards = mutableMapOf<HeroType, HeroPortraitCard>()
    private val catalogScroll = ScrollPane(grid, scrollStyle())
    private val backButton = control("Меню", "back", ::back)
    private var selected: HeroType? = null
    private var lastCard: HeroPortraitCard? = null
    private var lastSelected: HeroType? = null
    private var columns = 0
    val detailOpen: Boolean get() = selected != null

    init {
        root.pad(34f, 54f, 26f, 54f)
        val header = Table()
        header.add(backButton).width(138f).height(46f).left()
        header.add(title("Герои")).expandX().left().padLeft(24f)
        header.add(caption("${catalog.draft.heroes().size} героев")).right()
        root.add(header).growX().padBottom(8f).row()
        root.add(caption("Выберите героя, чтобы узнать о его способностях.")).left().padLeft(162f).padBottom(24f).row()
        root.add(Image(line())).growX().height(1f).padBottom(18f).row()
        catalogScroll.setScrollingDisabled(true, false)
        catalogScroll.setFadeScrollBars(false)
        catalogScroll.setSmoothScrolling(false)
        catalogScroll.setFlingTime(0f)
        catalogScroll.setOverscroll(false, false)
        root.add(catalogScroll).grow().row()
        root.add(caption("Баба-яга и Supernova появляются через способности других героев и не участвуют в драфте.").apply {
            setWrap(true)
        }).growX().minWidth(0f).left().padTop(18f)
        detailLayer.isVisible = false
        detailLayer.touchable = Touchable.enabled
        stage.addActor(detailLayer)
        buildGrid(4)
    }

    private fun buildGrid(groupColumns: Int) {
        if (groupColumns == columns) return
        columns = groupColumns
        grid.clearChildren()
        cards.clear()
        catalog.groups.forEachIndexed { index, role ->
            val heroes = catalog.heroes(role)
            val column = Table().top().pad(0f, 12f, 22f, 12f).apply { name = "group-${role.name}" }
            val heading = Table()
            heading.add(Label(catalog.groupName(role), Label.LabelStyle(fonts.heading, MenuDecoration.BURGUNDY))).left()
            heading.add(caption("${heroes.size}")).expandX().right()
            column.add(heading).colspan(2).growX().pad(8f, 4f, 14f, 4f).row()
            heroes.forEachIndexed { heroIndex, hero ->
                val region = assets.heroSprite(hero)
                val card = if (region != null) HeroPortraitCard(region, guide.entry(hero).name, fonts.body, decoration) {
                    reveal(hero, it)
                }.also { cards[hero] = it; it.isChecked = hero == lastSelected } else control(catalog.name(hero), "hero-${hero.name}") {}
                card.name = "hero-${hero.name}"
                column.add(card).width(140f).height(186f).pad(5f)
                if (heroIndex % 2 == 1) column.row()
            }
            if (heroes.size % 2 == 1) column.add().width(140f).pad(5f)
            grid.add(column).expandX().top().padBottom(8f)
            if (index % groupColumns == groupColumns - 1) grid.row()
        }
        grid.invalidateHierarchy()
        lastCard = lastSelected?.let(cards::get)
    }

    private fun reveal(hero: HeroType, card: HeroPortraitCard) {
        if (detailOpen) return
        selected = hero
        lastCard?.isChecked = false
        lastCard = card
        lastSelected = hero
        card.isChecked = true
        val source = card.portraitBounds()
        root.isVisible = false
        backButton.name = "catalog-back"
        detailLayer.clearChildren()
        detailLayer.clearActions()
        detailLayer.color.a = 0f
        detailLayer.isVisible = true
        buildDetails(hero, card, source)
        detailLayer.addAction(Actions.fadeIn(.18f))
    }

    private fun buildDetails(hero: HeroType, card: HeroPortraitCard, source: Rectangle? = null, scrollY: Float = 0f) {
        val width = viewport.worldWidth
        detailLayer.setBounds(0f, 0f, width, 900f)
        val header = Table().apply { setBounds(54f, 778f, width - 108f, 86f) }
        val close = control("Все герои", "back", ::back)
        header.add(close).width(174f).height(46f).left()
        header.add(title(guide.entry(hero).name)).expandX().left().padLeft(30f)
        header.add(caption(catalog.groupName(DraftRole.of(catalog.definition(hero))))).right()
        detailLayer.addActor(header)
        detailLayer.addActor(Image(line()).apply { setBounds(54f, 766f, width - 108f, 1f) })
        val portraitWidth = if (width >= 1280f) 490f else 270f
        val portraitHeight = if (width >= 1280f) 656f else 390f
        val portraitY = 730f - portraitHeight
        val portraitX = 54f
        val textX = portraitX + portraitWidth + 46f
        detailLayer.addActor(Table().apply {
            background = surface("E2CFB8")
            setBounds(portraitX, portraitY, portraitWidth, portraitHeight)
            touchable = Touchable.disabled
        })
        val region = card.fullRegion
        val fit = minOf((portraitWidth - 24f) / region.regionWidth, (portraitHeight - 26f) / region.regionHeight)
        val modelWidth = region.regionWidth * fit
        val modelHeight = region.regionHeight * fit
        val target = Rectangle(portraitX + (portraitWidth - modelWidth) / 2f, portraitY + (portraitHeight - modelHeight) / 2f, modelWidth, modelHeight)
        detailLayer.addActor(if (source != null) HeroRevealActor(card.portraitRegion, region, source, target)
            else Image(region).apply { setBounds(target.x, target.y, target.width, target.height) })
        val scroll = HeroDetailsPane(guide.entry(hero), skin, font = fonts.body, scrollStyle = scrollStyle()).apply {
            name = "hero-description"
            setBounds(textX, 74f, width - textX - 54f, 656f)
        }
        detailLayer.addActor(scroll)
        scroll.validate()
        scroll.scrollY = scrollY
        scroll.updateVisualScroll()
        detailLayer.addActor(caption("Esc — вернуться к каталогу").apply { setPosition(54f, 28f) })
        stage.scrollFocus = scroll
        stage.keyboardFocus = close
    }

    override fun back() {
        if (!detailOpen) { navigation.menu(); return }
        selected = null
        stage.scrollFocus = null
        stage.keyboardFocus = lastCard
        backButton.name = "back"
        root.isVisible = true
        detailLayer.clearActions()
        detailLayer.isVisible = false
        detailLayer.clearChildren()
    }

    private fun title(value: String) = Label(value, Label.LabelStyle(fonts.display, MenuDecoration.BURGUNDY))
    private fun caption(value: String) = Label(value, Label.LabelStyle(fonts.body, Color.valueOf("806B65")))
    private fun surface(hex: String) = TextureRegionDrawable(TextureRegion(assets.pixel)).tint(Color.valueOf(hex))
    private fun line() = surface("CDB9A5")
    private fun scrollStyle() = ScrollPane.ScrollPaneStyle().apply {
        vScroll = surface("D7C2AC").apply { minWidth = 4f }
        vScrollKnob = surface("A76C65").apply { minWidth = 4f; minHeight = 42f }
    }

    private fun control(value: String, id: String, action: () -> Unit) = TextButton(value, TextButton.TextButtonStyle().apply {
        font = fonts.control
        fontColor = MenuDecoration.BURGUNDY
        overFontColor = MenuDecoration.BURGUNDY
        downFontColor = MenuDecoration.IVORY
        up = surface("E9D9BE")
        over = surface("DFBFA9")
        down = surface("522631")
    }).apply {
        name = id
        setProgrammaticChangeEvents(false)
        addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) { if (!isDisabled) action() }
        })
    }

    override fun drawBackground() {
        decoration.fill(batch, Color.valueOf("EDE1CE"), 0f, 0f, viewport.worldWidth, 900f)
        decoration.fill(batch, MenuDecoration.BURGUNDY, 0f, 894f, viewport.worldWidth, 6f)
    }

    override fun resize(width: Int, height: Int) {
        viewport.setWorldSize((900f * width / height.coerceAtLeast(1)).coerceAtLeast(960f), 900f)
        super.resize(width, height)
        buildGrid(if (viewport.worldWidth >= 1430f) 4 else 2)
        selected?.let { hero ->
            val scroll = detailLayer.findActor<HeroDetailsPane>("hero-description")?.scrollY ?: 0f
            detailLayer.clearChildren()
            lastCard = cards.getValue(hero).apply { isChecked = true }
            buildDetails(hero, cards.getValue(hero), scrollY = scroll)
        }
    }

    override fun dispose() { super.dispose(); fonts.dispose() }
}
