package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Circle
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Scaling
import game.heroes.HeroType
import model.FigureColor
import org.mobachess.assets.GameAssets
import org.mobachess.assets.setUiFontScale
import org.mobachess.match.state.OnlineSide
import org.mobachess.presentation.help.HelpContext
import org.mobachess.presentation.help.HeroAbilityHelp
import org.mobachess.presentation.hud.OnlineHeroHudModel
import org.mobachess.render.CircularPortraitRenderer

internal data class OnlineHudStatus(val connected: Boolean, val finished: Boolean, val rolling: Boolean)

internal class OnlineHeroPortrait(private val assets: GameAssets, private val framed: Boolean = false) : Actor() {
    private val renderer = CircularPortraitRenderer()
    private var region: TextureRegion? = null

    fun show(model: OnlineHeroHudModel, help: AbilityHelpTooltip) {
        clearListeners()
        val piece = model.piece
        val hero = HeroType.entries.firstOrNull { it.name == piece?.heroId }
        region = hero?.let(assets::heroPortrait) ?: hero?.let(assets::heroSprite)
            ?: piece?.let {
                assets.regularSprite(it.body.lowercase(), if (it.side == OnlineSide.WHITE) FigureColor.WHITE else FigureColor.BLACK)
            }
        val guideId = if (piece?.body == "EGG") "EGG" else piece?.heroId
        help.attachOverview(this, HeroAbilityHelp.guide(guideId), showOnClick = framed)
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        val image = region ?: return
        val previous = batch.packedColor
        val circle = Circle(x + width / 2, y + height / 2, width / 2)
        if (framed) {
            assets.uiShapes.draw(batch) {
                batch.setColor(.78f, .61f, .34f, parentAlpha)
                assets.uiShapes.circle(batch, circle.x, circle.y, circle.radius)
                batch.setColor(.09f, .07f, .06f, parentAlpha)
                assets.uiShapes.circle(batch, circle.x, circle.y, circle.radius - 2f)
            }
            circle.radius -= 3f
        }
        batch.setColor(1f, 1f, 1f, parentAlpha)
        renderer.draw(batch, image, circle)
        batch.packedColor = previous
    }
}

internal fun Group.hudIcon(
    style: ImageButton.ImageButtonStyle, rect: Rectangle, id: String, action: (() -> Unit)?
): ImageButton {
    val button = ImageButton(style).apply {
        name = id
        image.setScaling(Scaling.fit)
        imageCell.grow().pad(2f)
        setBounds(rect.x, rect.y, rect.width, rect.height)
        setProgrammaticChangeEvents(false)
        // Информационный слот принимает наведение, но не переключается при нажатии.
        if (action == null) removeListener(clickListener)
        else addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) {
                if (!isDisabled) action()
            }
        })
    }
    addActor(button)
    return button
}

/** Обе панели получают один и тот же слот. Действие и обозначение клавиши есть только в нижней. */
internal class OnlineSkillView(private val assets: GameAssets, private val skin: Skin, val help: AbilityHelpTooltip) {
    private val chargeBackground = TextureRegionDrawable(TextureRegion(assets.pixel)).tint(Color.valueOf("100E0EE6"))

    fun add(
        parent: Group, model: OnlineHeroHudModel, index: Int, status: OnlineHudStatus,
        rect: Rectangle, prefix: String, selected: Boolean = false, action: (() -> Unit)? = null
    ) {
        val skill = model.skills[index]
        val ability = skill.ability
        val ready = status.connected && model.own && !status.finished && ability?.available == true && !status.rolling
        val icon = skill.iconPath?.let(assets::skillIcon)
        val id = if (index < 2) "$prefix-skill-$index" else "$prefix-extra-${index - 2}"
        val style = HudIconStyles.skill(icon, assets.pixel, model.own && !skill.passive)
        if (action == null && ready) style.up = style.over
        val button = parent.hudIcon(style, rect, id, action)
        button.isDisabled = !ready
        button.isChecked = selected
        val reason = when {
            !model.own || skill.passive -> ""
            !status.connected -> "Нет подключения к серверу"
            status.finished -> "Матч завершён"
            ready -> "Готово"
            else -> unavailableReason(ability?.code)
        }
        if (model.piece?.body == "EGG") {
            help.attachOverview(button, HeroAbilityHelp.guide("EGG"))
        } else {
            help.attach(button, HeroAbilityHelp.resolve(model.piece?.heroId, index, ability?.id, HelpContext.ONLINE),
                skill.title, index, reason, ability?.borrowed == true, showKey = action != null)
        }

        fun labelAt(text: String, bounds: Rectangle, suffix: String, scale: Float, badge: Boolean = false) {
            parent.addActor(Label(text, skin, "small").apply {
                name = "$prefix-$suffix"
                if (badge) this.style = Label.LabelStyle(this.style).apply { background = chargeBackground }
                setAlignment(Align.center)
                setWrap(true)
                setUiFontScale(scale)
                setBounds(bounds.x, bounds.y, bounds.width, bounds.height)
                touchable = Touchable.disabled
            })
        }
        if (icon == null) labelAt(if (skill.passive) "Пасс." else skill.title, rect, "skill-fallback-$index", .7f)
        if (index == 0 && model.cooldown != null && model.cooldown > 0)
            labelAt(model.cooldown.toString(), rect, "cooldown", 1.4f)
        if (index == 1 && model.ultimateCharge != null)
            labelAt(model.ultimateCharge.toString(), Rectangle(rect.x + rect.width - 25, rect.y + 2, 23f, 22f), "ultimate-charge", 1f, badge = action == null)
        if (index >= 2 && ability?.borrowed == true)
            labelAt("Копия", Rectangle(rect.x - 10, rect.y + rect.height, 68f, 15f), "extra-caption-${index - 2}", .65f)
        if (index < 2 && action != null) parent.addActor(SkillKeyBadge(assets, index, rect).apply {
            name = "$prefix-key-${if (index == 0) "Q" else "W"}"
        })
    }

    private fun unavailableReason(code: String?): String = when (code) {
        "ABILITY_COOLDOWN" -> "Перезарядка"
        "ULTIMATE_NOT_READY" -> "Не хватает зарядов ульты"
        "ABILITY_ALREADY_USED" -> "Способность в этом ходу уже использована"
        "WRONG_PLAYER" -> "Ход соперника"
        "INVENTORY_FULL" -> "Нет свободного слота для предмета"
        "POTTED" -> "Фигура превращена в горшок"
        "STUNNED" -> "Фигура оглушена"
        "SILENCED" -> "Фигура под немотой"
        else -> "Сейчас недоступно"
    }
}
