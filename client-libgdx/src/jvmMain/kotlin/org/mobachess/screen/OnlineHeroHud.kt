package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Circle
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Scaling
import game.heroes.HeroType
import model.FigureColor
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.OnlineItemOffer
import org.mobachess.presentation.animation.BountyCoinAnimation
import org.mobachess.presentation.animation.EbisuLuckAnimation
import org.mobachess.presentation.help.ItemGuide
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import org.mobachess.presentation.hud.OnlineHeroHudModel
import org.mobachess.render.CircularPortraitRenderer
import org.mobachess.render.HudLayout
import org.mobachess.session.online.OnlineGameSession

/** Только представление и ввод: сервер подтверждает способности и использование предметов. */
internal class OnlineHeroHud(
    private val assets: GameAssets, private val skin: Skin,
    private val session: OnlineGameSession, private val surface: (String) -> Drawable
) : Group() {
    val layout = HudLayout(assets.texture(assets.hudPath).width, assets.texture(assets.hudPath).height)
    private val portrait = Portrait()
    private val controls = Group().apply { touchable = Touchable.childrenOnly }
    private val luckStatus = Label("", Label.LabelStyle(skin.get("small", Label.LabelStyle::class.java)).apply {
        background = surface("271D18F5")
        fontColor = Color.valueOf("FFE4A0")
    }).apply {
        name = "online-ebisu-luck-status"
        isVisible = false
        setAlignment(Align.center)
        touchable = Touchable.disabled
    }
    private val resources = Label("", skin, "small").apply { name = "online-hero-resources"; setAlignment(Align.center); touchable = Touchable.disabled }
    private val inventorySize = layout.itemSlot(0).width
    private val inventorySpacing = layout.itemSlot(1).x - layout.itemSlot(0).x - inventorySize
    val luckReels = EbisuLuckReelsView(assets, surface, inventorySize, inventorySpacing)
    private var signature = ""
    private val abilityHelp = AbilityHelpTooltip(assets, skin)
    fun hideHelp() = abilityHelp.hide()

    init {
        name = "online-hero-hud"; setBounds(0f, 0f, 1600f, 900f); touchable = Touchable.childrenOnly
        addActor(Image(TextureRegionDrawable(TextureRegion(assets.texture(assets.hudPath)))).apply {
            name = "online-hero-hud-art"; val b = layout.bounds; setBounds(b.x,b.y,b.width,b.height); touchable = Touchable.disabled
        })
        val circle = layout.portrait
        portrait.setBounds(circle.x-circle.radius,circle.y-circle.radius,circle.radius*2,circle.radius*2)
        addActor(portrait); addActor(controls)
        val first = layout.itemSlot(0)
        val last = layout.itemSlot(2)
        luckStatus.setBounds(first.x - 6f, first.y + first.height + 12f, last.x + last.width - first.x + 12f, 27f)
        resources.setBounds(layout.bounds.x, 197f, layout.bounds.width, 22f)
        addActor(luckStatus); addActor(resources)
        luckReels.setBounds(first.x-inventorySpacing/2,first.y+(first.height-inventorySize)/2,
            3*(inventorySize+inventorySpacing),inventorySize)
        addActor(luckReels)
    }

    fun refresh(focusedId: Int?, luck: OnlineAbilityTimeline.Playing?) {
        val state = session.state
        isVisible = state != null
        val offer = state?.items?.offer
        val model = OnlineHeroHudModel.from(state, luck?.event?.actorId ?: offer?.pieceId ?: focusedId)
        val key = "$offer:${session.resolvingOffer}:${state?.version}:$model:${session.connected}:${session.selectedAbility}:${session.selectedBorrowed}:${session.selectedItemSlot}:${luck?.event?.id}"
        if (key != signature) {
            abilityHelp.hide()
            signature = key; controls.clearChildren()
            portrait.listeners.clear()
            resources.setText(when {
                model.cooldown != null -> "КД: ${model.cooldown}   •   Заряды ульты: ${model.ultimateCharge}"
                model.piece != null && !model.own -> "Предметы соперника"
                else -> ""
            })
            val hero = model.piece?.heroId?.let { id -> HeroType.entries.firstOrNull { it.name == id } }
            portrait.fitModel = model.piece?.pocketWarrior == true
            portrait.region = hero?.let(assets::heroPortrait) ?: hero?.let(assets::heroSprite)
                ?: model.piece?.let {
                    val color = if (it.side == org.mobachess.match.state.OnlineSide.WHITE) FigureColor.WHITE else FigureColor.BLACK
                    assets.regularSprite(it.body.lowercase(), color, it.pocketWarrior)
                }
            val guideId = if (model.piece?.body == "EGG") "EGG" else model.piece?.heroId
            abilityHelp.attachOverview(portrait, org.mobachess.presentation.help.HeroAbilityHelp.guide(guideId))
            model.skills.forEach { skill ->
                val index = skill.slot
                val ability = skill.ability
                val ready = session.connected && model.own && state?.outcome?.finished == false && ability?.available == true && luck == null && offer == null
                val rect = if (index < 2) layout.skillSlot(index) else layout.skillSlot((index-2)%2).let {
                    Rectangle(it.x+11f,it.y+it.height+8f+((index-2)/2)*58f,48f,48f)
                }
                val icon = skill.iconPath?.let(assets::skillIcon)
                val image = icon?.let(::TextureRegionDrawable)
                val button = iconButton(image,image,rect,if(index<2) "online-hud-skill-$index" else "online-hud-extra-${index-2}",
                    HudIconStyles.skill(icon,assets.pixel,model.own && !skill.passive)) {
                    val id = model.piece?.id ?: return@iconButton
                    if(session.selectedPiece != id) session.select(id)
                    ability?.let { session.selectAbility(it.id,it.borrowed) }
                }
                button.isDisabled = !ready
                button.isChecked = ability != null && session.selectedAbility == ability.id && session.selectedBorrowed == ability.borrowed && session.selectedPiece == model.piece?.id
                val reason = when {
                    !model.own || skill.passive -> ""
                    !session.connected -> "Нет подключения к серверу"
                    state?.outcome?.finished == true -> "Матч завершён"
                    ready && ability?.id == EbisuLuckAnimation.ABILITY && model.inventory.size == 3 && model.inventory.none { it == null } ->
                        "Инвентарь полон. Улов можно только продать"
                    ready -> "Готово"
                    else -> unavailableReason(ability?.code)
                }
                if (model.piece?.body == "EGG") {
                    abilityHelp.attachOverview(button, org.mobachess.presentation.help.HeroAbilityHelp.guide("EGG"))
                } else {
                    abilityHelp.attach(button,
                        org.mobachess.presentation.help.HeroAbilityHelp.resolve(model.piece?.heroId, index,
                            ability?.id, org.mobachess.presentation.help.HelpContext.ONLINE),
                        skill.title, index, reason, ability?.borrowed == true)
                }
                if (icon == null) labelAt(if(skill.passive) "Пасс." else skill.title,rect,"online-hud-skill-fallback-$index",.7f)
                if(index==0 && model.cooldown != null && model.cooldown>0) labelAt(model.cooldown.toString(),rect,"online-hud-cooldown",1.4f)
                if(index==1 && model.ultimateCharge != null) labelAt(model.ultimateCharge.toString(),Rectangle(rect.x+rect.width-25,rect.y+2,23f,22f),"online-hud-ultimate-charge",1f)
                if(index>=2 && ability?.borrowed == true) labelAt("Копия",Rectangle(rect.x-10,rect.y+rect.height,68f,15f),"online-hud-extra-caption-${index-2}",.65f)
                if(index < 2) controls.addActor(SkillKeyBadge(assets,index,rect).apply {
                    name = "online-hud-key-${if(index == 0) "Q" else "W"}"
                })
            }
            if (offer != null && luck == null) {
                showOffer(offer)
            } else for(slot in 0..2) {
                val itemId = model.inventory.getOrNull(slot)
                val image = itemId?.let(assets::itemIcon)?.let(::TextureRegionDrawable)
                val button = iconButton(image,image,layout.itemSlot(slot),"online-use-item-$slot") {
                    val id = model.piece?.id ?: return@iconButton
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
        luckStatus.isVisible = luck != null || offer != null
        resources.isVisible = !luckStatus.isVisible
        if (luck == null && offer != null) {
            luckStatus.setText(when {
                !session.connected -> "Ожидаем подключения…"
                session.resolvingOffer -> "Подтверждаем выбор…"
                !offer.canTake -> "Инвентарь полон"
                else -> "Выберите один предмет"
            })
        } else if (luck != null) {
            val winner = luck.event.effectAttributes["item"].orEmpty()
            luckStatus.setText(when {
                luck.event.effectAttributes["choice"] == "true" -> "Богатый улов"
                luck.age < EbisuLuckAnimation.lastStop -> "Испытывает удачу..."
                winner.isEmpty() -> "Ничего не выпало"
                else -> "Выигрыш: " + (state?.items?.catalog?.firstOrNull { it.itemId == winner }?.name ?: winner)
            })
        }
    }

    private fun showOffer(offer: OnlineItemOffer) {
        val enabled = session.connected && !session.resolvingOffer
        offer.items.forEachIndexed { index, id ->
            val rect = layout.itemSlot(index)
            val image = assets.itemIcon(id)?.let(::TextureRegionDrawable)
            val style = ImageButton.ImageButtonStyle().apply {
                imageUp = image
                imageDisabled = image
                up = surface("C9A15A")
                over = surface("FFF1A3")
                down = surface("A87531")
                disabled = surface("574E40")
            }
            val item = iconButton(image, image, rect, "online-catch-item-$index", style) {
                session.resolveItemOffer(id)
            }
            item.isDisabled = !enabled || !offer.canTake
            if (!offer.canTake) item.image.color = Color(.6f, .6f, .6f, 1f)
            val guide = ItemGuide.entry(id)
            val title = session.state?.items?.catalog?.firstOrNull { it.itemId == id }?.name ?: id
            tooltip(item, if (guide == null) title else "$title\n${guide.description}")
        }

        val first = layout.itemSlot(0)
        val last = layout.itemSlot(2)
        // Лицевая сторона монеты с бликом в десятом кадре спрайт-листа.
        val coin = TextureRegion(assets.texture(BountyCoinAnimation.PATH), 346, 530, 144, 144)
        val button = Button(Button.ButtonStyle().apply {
            up = surface("BF9958")
            over = surface("FFE099")
            down = surface("906738")
            disabled = surface("645748")
        }).apply {
            name = "online-sell-catch"
            setBounds(first.x - 6f, first.y - 44f, last.x + last.width - first.x + 12f, 32f)
            setProgrammaticChangeEvents(false)
            isDisabled = !enabled
            val content = Table().apply {
                background = surface("301F19")
                touchable = Touchable.disabled
                add(Label("Продать улов  +${offer.saleGold}", this@OnlineHeroHud.skin, "small").apply {
                    color = Color.valueOf("FFE4A0")
                    setUiFontScale(1f)
                })
                add(Image(coin)).size(24f).padLeft(3f)
            }
            add(content).grow().pad(2f)
            addListener(object : ChangeListener() {
                override fun changed(event: ChangeEvent?, actor: Actor?) {
                    if (!isDisabled) session.resolveItemOffer("SELL")
                }
            })
        }
        controls.addActor(button)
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

    private fun unavailableReason(code: String?): String = when (code) {
        "ABILITY_COOLDOWN" -> "Перезарядка"
        "ULTIMATE_NOT_READY" -> "Не хватает зарядов ульты"
        "ABILITY_ALREADY_USED" -> "Способность в этом ходу уже использована"
        "WRONG_PLAYER" -> "Ход соперника"
        "NO_REVIVAL_TARGET" -> "Нет погибших союзников для воскрешения"
        "NO_REVIVAL_SPACE" -> "Нет свободной клетки на своей половине"
        "NO_SUMMON_SPACE" -> "Нет свободной клетки на горизонтали пешек"
        "INVENTORY_FULL" -> "Нет свободного слота для предмета"
        "POTTED" -> "Фигура превращена в горшок"
        "STUNNED" -> "Фигура оглушена"
        "SILENCED" -> "Фигура под немотой"
        else -> "Сейчас недоступно"
    }

    private fun iconButton(up: Drawable?,disabled: Drawable?,rect: Rectangle,id: String,style: ImageButton.ImageButtonStyle? = null,action: () -> Unit): ImageButton {
        val button = ImageButton(style ?: ImageButton.ImageButtonStyle().apply {
            imageUp=up;imageDisabled=disabled;checked=surface("9F804A99");over=surface("D3B67255");down=surface("9F804A99")
        }).apply {
            name=id;image.setScaling(Scaling.fit);imageCell.grow().pad(2f);setBounds(rect.x,rect.y,rect.width,rect.height)
            setProgrammaticChangeEvents(false)
            addListener(object : ChangeListener(){override fun changed(event: ChangeEvent?,actor: Actor?){if(!isDisabled) action()}})
        }
        controls.addActor(button);return button
    }
    private fun labelAt(text: String,rect: Rectangle,id: String,scale: Float) {
        controls.addActor(Label(text,skin,"small").apply {name=id;setAlignment(Align.center);setWrap(true);setUiFontScale(scale);setBounds(rect.x,rect.y,rect.width,rect.height);touchable=Touchable.disabled})
    }
    private fun tooltip(actor: Actor,text: String) {
        val hint=Label(text,skin,"small").apply {setWrap(true)}
        actor.addListener(Tooltip(hint).apply {container.width(260f).pad(10f);container.background=surface("17212BF2")})
    }
    private class Portrait : Actor() {
        var region: TextureRegion?=null
        var fitModel = false
        private val renderer=CircularPortraitRenderer()
        init {name="online-hero-portrait";touchable=Touchable.enabled}
        override fun draw(batch: Batch,parentAlpha: Float) {
            val image=region ?: return
            val previous=Color(batch.color);batch.setColor(1f,1f,1f,parentAlpha)
            if (fitModel) {
                // У Pocket Warrior шлем и основание должны целиком помещаться в круг.
                val scale = width / kotlin.math.hypot(image.regionWidth.toFloat(), image.regionHeight.toFloat())
                val w = image.regionWidth * scale
                val h = image.regionHeight * scale
                batch.draw(image, x + (width - w) / 2f, y + (height - h) / 2f, w, h)
            } else {
                renderer.draw(batch, image, Circle(x + width / 2, y + height / 2, width / 2))
            }
            batch.color = previous
        }
    }
}
