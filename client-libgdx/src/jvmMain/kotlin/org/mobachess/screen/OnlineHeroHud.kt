package org.mobachess.screen

import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Tooltip
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.EbisuLuckAnimation
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import org.mobachess.presentation.hud.OnlineHeroHudModel
import org.mobachess.render.HudLayout
import org.mobachess.session.online.OnlineGameSession

/** Только представление и ввод: сервер подтверждает способности и использование предметов. */
internal class OnlineHeroHud(
    private val assets: GameAssets, private val skin: Skin,
    private val session: OnlineGameSession, private val surface: (String) -> Drawable
) : Group() {
    val layout = HudLayout(assets.texture(assets.hudPath).width, assets.texture(assets.hudPath).height)
    private val portrait = OnlineHeroPortrait(assets).apply { name = "online-hero-portrait" }
    val sidebar = OnlineHeroSidebar(assets, skin, session.sandbox)
    private val controls = Group().apply { touchable = Touchable.childrenOnly }
    private val luckStatus = Label("", skin).apply { name = "online-ebisu-luck-status"; isVisible = false; setAlignment(Align.center); setUiFontScale(.88f); touchable = Touchable.disabled }
    private val resources = Label("", skin, "small").apply { name = "online-hero-resources"; setAlignment(Align.center); touchable = Touchable.disabled }
    private val inventorySize = layout.itemSlot(0).width
    private val inventorySpacing = layout.itemSlot(1).x - layout.itemSlot(0).x - inventorySize
    val luckReels = EbisuLuckReelsView(assets, surface, inventorySize, inventorySpacing)
    private var signature = ""
    private val abilityHelp = AbilityHelpTooltip(assets, skin)
    private val skills = OnlineSkillView(assets, skin, abilityHelp)
    fun hideHelp() {
        abilityHelp.hide()
        sidebar.hideHelp()
    }

    init {
        name = "online-hero-hud"; setBounds(0f, 0f, 1600f, 900f); touchable = Touchable.childrenOnly
        addActor(Image(TextureRegionDrawable(TextureRegion(assets.texture(assets.hudPath)))).apply {
            name = "online-hero-hud-art"; val b = layout.bounds; setBounds(b.x,b.y,b.width,b.height); touchable = Touchable.disabled
        })
        val circle = layout.portrait
        portrait.setBounds(circle.x-circle.radius,circle.y-circle.radius,circle.radius*2,circle.radius*2)
        addActor(portrait); addActor(controls)
        luckStatus.setBounds(layout.bounds.x, 219f, layout.bounds.width, 25f)
        resources.setBounds(layout.bounds.x, 197f, layout.bounds.width, 22f)
        addActor(luckStatus); addActor(resources)
        val first = layout.itemSlot(0)
        luckReels.setBounds(first.x-inventorySpacing/2,first.y+(first.height-inventorySize)/2,
            3*(inventorySize+inventorySpacing),inventorySize)
        addActor(luckReels)
    }

    fun refresh(focusedId: Int?, luck: OnlineAbilityTimeline.Playing?) {
        val state = session.state
        isVisible = state != null
        val status = OnlineHudStatus(session.connected, state?.outcome?.finished == true, luck != null)
        sidebar.refresh(state, status)
        val model = OnlineHeroHudModel.from(state, luck?.event?.actorId ?: focusedId)
        val key = "${state?.version}:$model:${session.connected}:${session.selectedAbility}:${session.selectedBorrowed}:${session.selectedItemSlot}:${luck?.event?.id}"
        if (key != signature) {
            abilityHelp.hide()
            signature = key; controls.clearChildren()
            portrait.show(model, abilityHelp)
            resources.setText(when {
                model.cooldown != null -> "КД: ${model.cooldown}   •   Заряды ульты: ${model.ultimateCharge}"
                model.piece != null && !model.own -> "Предметы соперника"
                else -> ""
            })
            model.skills.forEachIndexed { index, skill ->
                val ability = skill.ability
                val rect = if (index < 2) layout.skillSlot(index) else layout.skillSlot((index-2)%2).let {
                    Rectangle(it.x+11f,it.y+it.height+8f+((index-2)/2)*58f,48f,48f)
                }
                val selected = ability != null && session.selectedAbility == ability.id &&
                    session.selectedBorrowed == ability.borrowed && session.selectedPiece == model.piece?.id
                skills.add(controls, model, index, status, rect, "online-hud", selected) {
                    val id = model.piece?.id ?: return@add
                    if (session.selectedPiece != id) session.select(id)
                    ability?.let { session.selectAbility(it.id, it.borrowed) }
                }
            }
            for(slot in 0..2) {
                val itemId = model.inventory.getOrNull(slot)
                val image = itemId?.let(assets::itemIcon)?.let(::TextureRegionDrawable)
                val style = ImageButton.ImageButtonStyle().apply {
                    imageUp = image
                    imageDisabled = image
                    checked = surface("9F804A99")
                    over = surface("D3B67255")
                    down = surface("9F804A99")
                }
                val button = controls.hudIcon(style, layout.itemSlot(slot), "online-use-item-$slot") {
                    val id = model.piece?.id ?: return@hudIcon
                    if(session.selectedPiece != id) session.select(id)
                    session.selectItem(slot)
                }
                button.isVisible = luck == null
                button.isDisabled = luck != null || model.piece?.let { session.canUseItem(it.id,slot) } != true
                button.isChecked = model.own && session.selectedItemSlot == slot && session.selectedPiece == model.piece?.id
                tooltip(button,state?.items?.catalog?.firstOrNull { it.itemId == itemId }?.name ?: if(itemId == null) "Свободный слот" else itemId)
            }
        }
        luckReels.present(luck)
        luckStatus.isVisible = luck != null
        if(luck != null) {
            val winner = luck.event.effectAttributes["item"].orEmpty()
            luckStatus.setText(when {
                luck.age < EbisuLuckAnimation.lastStop -> "Испытывает удачу..."
                winner.isEmpty() -> "Ничего не выпало"
                else -> "Выигрыш: " + (state?.items?.catalog?.firstOrNull { it.itemId == winner }?.name ?: winner)
            })
        }
    }

    fun activateSkill(index: Int): Boolean {
        require(index in 0..1)
        val luck = session.visuals.active.lastOrNull { it.ability == EbisuLuckAnimation.ABILITY }
        refresh(session.selectedPiece, luck)
        val button = controls.findActor<ImageButton>("online-hud-skill-$index") ?: return false
        if (!isVisible || !button.isVisible || button.isDisabled) return false
        button.fire(ChangeListener.ChangeEvent())
        return true
    }

    private fun tooltip(actor: Actor,text: String) {
        val hint=Label(text,skin,"small").apply {setWrap(true)}
        actor.addListener(Tooltip(hint).apply {container.width(260f).pad(10f);container.background=surface("17212BF2")})
    }
}
