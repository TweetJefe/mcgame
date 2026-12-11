package org.mobachess.screen.sandbox

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Scaling
import game.heroes.HeroType
import model.FigureColor
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.OnlineSide
import org.mobachess.match.state.OnlineSquare
import org.mobachess.match.state.SandboxCatalogEntry
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.screen.menu.ControlCard
import org.mobachess.screen.menu.bindCommand
import org.mobachess.screen.menu.bindSelection

/** Модальное меню инструментов. Расстановка и сброс исполняются только сервером. */
class OnlineSandboxPanel(private val session: OnlineGameSession, private val assets: GameAssets, private val skin: Skin) : Table() {
    private val choices=Table().top()
    private val status=Label("",skin).apply { setUiFontScale(.75f); setWrap(true) }
    private val hint=Label("Выберите фигуру, затем свободную клетку на доске.",skin).apply { setUiFontScale(.75f); setWrap(true) }
    private var side=OnlineSide.WHITE
    private var group="FIGURES"
    private var catalog: List<SandboxCatalogEntry> = emptyList()
    private var tool: SandboxCatalogEntry? = null
    private val colorButtons=mutableMapOf<OnlineSide,TextButton>()
    private val groupButtons=mutableMapOf<String,TextButton>()
    private val commands=mutableListOf<TextButton>()
    private val mutationCommands=setOf("sandbox-next","sandbox-resources","sandbox-clear")
    val placementHint: String? get() = tool?.let { "Поставить: ${it.title} • ${if(side==OnlineSide.WHITE) "белые" else "чёрные"} • ПКМ — отмена" }

    init {
        name="online-sandbox-panel"; setFillParent(true); isVisible=false
        background=TextureRegionDrawable(com.badlogic.gdx.graphics.g2d.TextureRegion(assets.pixel)).tint(Color(0f,0f,0f,.65f))
        val panel=Table().apply {
            background=TextureRegionDrawable(com.badlogic.gdx.graphics.g2d.TextureRegion(assets.pixel)).tint(Color.valueOf("25211EF5"))
            pad(20f)
        }
        panel.add(Label("ПЕСОЧНИЦА · РЕДАКТОР",skin)).left().expandX()
        panel.add(button("Закрыть","sandbox-close") { isVisible=false }).width(130f).height(38f).row()
        panel.add(status).colspan(2).width(600f).padTop(12f).padBottom(10f).row()
        val actions=Table()
        actions.add(button("Следующий ход","sandbox-next") { session.endTurn() }).width(190f).height(36f).pad(3f)
        actions.add(button("Сброс ресурсов","sandbox-resources") { session.sandboxResetResources() }).width(190f).height(36f).pad(3f)
        actions.add(button("Очистить доску","sandbox-clear") { cancelPlacement(); session.sandboxClear() }).width(190f).height(36f).pad(3f)
        panel.add(actions).colspan(2).padBottom(8f).row()
        val colors=Table()
        OnlineSide.entries.forEach { color ->
            colors.add(selectionButton(if(color==OnlineSide.WHITE) "Белые" else "Чёрные","sandbox-color-${color.name}") {
                side=color; session.clearSelection(); rebuild()
            }.also { colorButtons[color]=it }).width(140f).height(34f).pad(3f)
        }
        colors.add(button("Выбор / ход","sandbox-play") { cancelPlacement(); isVisible=false }).width(180f).height(34f).pad(3f)
        panel.add(colors).colspan(2).padBottom(8f).row()
        val tabs=Table()
        listOf("FIGURES" to "Фигуры","PAWN" to "Пешки","KNIGHT" to "Кони","BISHOP" to "Слоны","ROOK" to "Ладьи","SPECIAL" to "Особые").forEach { (id,title) ->
            tabs.add(selectionButton(title,"sandbox-group-$id") { group=id; rebuild() }
                .also { groupButtons[id]=it }).width(90f).height(32f).pad(3f)
        }
        panel.add(tabs).colspan(2).padBottom(8f).row()
        panel.add(ScrollPane(choices,ScrollPane.ScrollPaneStyle()).apply {
            setScrollingDisabled(true,false); setFadeScrollBars(false)
        }).colspan(2).width(600f).height(400f).row()
        panel.add(hint).colspan(2).width(600f).minHeight(50f).padTop(8f)
        add(panel)
        syncSelection()
    }
    private fun button(title: String,id: String,action: () -> Unit)=TextButton(title,skin).apply {
        name=id; label.setUiFontScale(.75f)
        commands+=this
    }.bindCommand { if(session.connected) action() }
    private fun selectionButton(title: String,id: String,action: () -> Unit)=TextButton(title,skin).apply {
        name=id; label.setUiFontScale(.75f)
    }.bindSelection { if(session.connected) action(); syncSelection() }
    private fun syncSelection() {
        colorButtons.forEach { (color,button) -> button.isChecked=side==color; button.isDisabled=!session.connected }
        groupButtons.forEach { (id,button) -> button.isChecked=group==id; button.isDisabled=!session.connected }
        commands.forEach {
            it.isChecked=false
            it.isDisabled=!session.connected || (session.sandboxEditorPending && it.name in mutationCommands)
        }
    }
    fun open() { session.clearSelection(); refresh(); rebuild(); isVisible=true; toFront() }
    fun cancelPlacement() { tool=null; hint.setText("Выберите фигуру, затем свободную клетку на доске."); rebuild() }
    fun place(square: OnlineSquare): Boolean {
        val entry=tool ?: return false
        session.sandboxPlace(entry,side,square)
        return true
    }
    fun refresh() {
        val entries=session.sandboxState?.catalog.orEmpty()
        if(entries!=catalog) { catalog=entries; tool=tool?.takeIf { it in catalog }; rebuild() }
        syncSelection()
        choices.children.filterIsInstance<Button>().forEach { it.isDisabled=!session.connected }
        val current=session.state
        val turn=if(current==null) session.status else "Ход ${current.turnNumber}: ${if(current.activeSide==OnlineSide.WHITE) "белые" else "чёрные"}. Ульты готовы, КД и лимит кастов отключены."
        status.setText(listOfNotNull(turn,session.sandboxEditorStatus).joinToString("\n"))
    }
    private fun rebuild() {
        syncSelection()
        choices.clearChildren()
        catalog.filter { if(group=="FIGURES") it.heroId==null else it.heroId!=null && if(group=="SPECIAL") it.body !in setOf("PAWN","KNIGHT","BISHOP","ROOK") else it.body==group }.forEachIndexed { index,entry ->
            val card=ControlCard(skin).apply {
                name=entry.heroId?.let { "sandbox-hero-$it" } ?: "sandbox-piece-${entry.body}"
                pad(6f); setProgrammaticChangeEvents(false); isChecked=entry==tool; isDisabled=!session.connected
            }
            val hero=HeroType.entries.firstOrNull { it.name==entry.heroId }
            val color=if(side==OnlineSide.WHITE) FigureColor.WHITE else FigureColor.BLACK
            val region=hero?.let { assets.heroSprite(it,color) } ?: assets.regularSprite(entry.body.lowercase(),color)
            if(region!=null) card.add(Image(region).apply { setScaling(Scaling.fit); touchable=Touchable.disabled }).size(54f)
            val title=if(entry.heroId==null) mapOf("PAWN" to "Пешка","KNIGHT" to "Конь","BISHOP" to "Слон","ROOK" to "Ладья","QUEEN" to "Ферзь","KING" to "Король")[entry.body] ?: entry.title else entry.title
            card.add(card.caption(Label(title,skin).apply { setUiFontScale(.78f); setWrap(true) })).width(210f).left().padLeft(8f)
            card.addListener(object:ChangeListener() { override fun changed(event: ChangeEvent?,actor: Actor?) {
                if(card.isDisabled || !session.connected) return
                tool=entry; session.clearSelection(); hint.setText("$title: выберите свободную клетку. ПКМ отменяет инструмент."); isVisible=false
                rebuild()
            } })
            choices.add(card).width(290f).height(70f).pad(4f)
            if(index%2==1) choices.row()
        }
    }
}
