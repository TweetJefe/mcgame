package org.mobachess.screen

import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlinePiece
import org.mobachess.presentation.hud.OnlineHeroHudModel

/** У панели нет доступа к командам сессии. Состав определяется текущими фигурами, а не драфтом. */
internal class OnlineHeroSidebar(private val assets: GameAssets, skin: Skin, private val sandbox: Boolean) : Table() {
    private companion object {
        const val MAX_HEROES = 5
        const val ROW_SCALE = 1.1f
    }

    private val skills = OnlineSkillView(assets, skin, AbilityHelpTooltip(assets, skin))
    private var lastPieces: List<OnlinePiece>? = null
    private var lastStatus: OnlineHudStatus? = null

    init {
        name = "online-hero-sidebar"
        top()
        setRound(false)
        touchable = Touchable.childrenOnly
        isVisible = false
    }

    fun hideHelp() = skills.help.hide()

    fun refresh(state: ClientGameState?, status: OnlineHudStatus) {
        // При обновлении одних часов reducer сохраняет список фигур.
        if (state?.pieces === lastPieces && lastStatus == status) return
        lastPieces = state?.pieces
        lastStatus = status
        hideHelp()
        clearChildren()
        OnlineHeroHudModel.sidebarHeroes(state, sandbox).take(MAX_HEROES).forEach { model ->
            val prefix = "online-sidebar-${requireNotNull(model.piece).id}"
            val row = Group().apply {
                name = prefix
                setScale(ROW_SCALE)
                touchable = Touchable.childrenOnly
            }
            row.addActor(OnlineHeroPortrait(assets, framed = true).apply {
                name = "$prefix-portrait"
                setBounds(0f, 0f, 64f, 64f)
                show(model, skills.help)
            })
            for (index in 0 until minOf(2, model.skills.size)) {
                skills.add(row, model, index, status, Rectangle(80f + 66f * index, 3f, 58f, 58f), prefix)
            }
            add(row).size(204f * ROW_SCALE, 64f * ROW_SCALE).spaceBottom(12f).row()
        }
        isVisible = hasChildren()
        invalidateHierarchy()
    }
}
