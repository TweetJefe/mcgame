package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.Tooltip
import com.badlogic.gdx.scenes.scene2d.ui.TooltipManager
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.help.AbilityHelp
import org.mobachess.presentation.help.HeroGuide

/** Отдельный manager не меняет задержки предметных подсказок. Окно не перехватывает ввод. */
class AbilityHelpTooltip(private val assets: GameAssets, private val skin: Skin) {
    private val manager = object : TooltipManager() {
        override fun showAction(tooltip: Tooltip<*>) {
            tooltip.container.setTransform(false)
            tooltip.container.color = Color.WHITE
        }
        override fun hideAction(tooltip: Tooltip<*>) {
            tooltip.container.clearActions()
            tooltip.container.remove()
        }
    }.apply {
        initialTime = .35f
        subsequentTime = .1f
        resetTime = .2f
        animations = false
        maxWidth = 480f
    }

    fun hide() = manager.hideAll()

    fun attach(actor: Actor, help: AbilityHelp?, fallback: String, slot: Int,
               availability: String = "", borrowed: Boolean = false, showKey: Boolean = true) {
        val panel = Table().apply { name = "ability-help-popup"; touchable = Touchable.disabled }
        val title = help?.title ?: fallback
        line(panel, (if (borrowed && !title.startsWith("Копия: ")) "Копия: " else "") + title, gold = true, scale = 1.15f)
        if (help != null) {
            val category = when {
                help.passive && help.slot == 1 -> "Пассивный ультимейт"
                help.passive -> "Пассивная способность"
                help.slot == 1 -> "Ультимейт"
                else -> "Навык"
            }
            val key = if (showKey && !help.passive && slot in 0..1) " · ${if (slot == 0) "Q" else "W"}" else ""
            line(panel, "$category$key · ${help.heroName}", muted = true)
            line(panel, help.description)
            help.details.forEach { line(panel, "• $it") }
            if (!borrowed && help.cooldown.isNotBlank()) line(panel, if (help.passive) help.cooldown else "Перезарядка: ${help.cooldown}", muted = true)
            if (borrowed) line(panel, "Копия применяется один раз, без обычной перезарядки исходной способности.", muted = true)
        } else {
            line(panel, "Описание способности пока недоступно.")
        }
        if (availability.isNotBlank()) line(panel, availability, gold = true)
        install(actor, panel)
    }

    fun attachOverview(actor: Actor, guide: HeroGuide?, showOnClick: Boolean = false) {
        if (guide == null) return
        val panel = Table().apply { name = "hero-help-popup"; touchable = Touchable.disabled }
        line(panel, guide.heroName, gold = true, scale = 1.15f)
        line(panel, guide.overview)
        install(actor, panel, showOnClick)
    }

    private fun line(panel: Table, text: String, gold: Boolean = false, muted: Boolean = false, scale: Float = 1f) {
        val style = skin.optional("small", Label.LabelStyle::class.java) ?: Label.LabelStyle(assets.small, Color.WHITE)
        val label = Label(text, style).apply {
            setWrap(true); setUiFontScale(scale)
            color = Color.valueOf(if (gold) "E5C88B" else if (muted) "BCC7CF" else "F0ECE4")
        }
        panel.add(label).width(448f).left().padBottom(8f).row()
    }

    private fun install(actor: Actor, panel: Table, showOnClick: Boolean = false) {
        val lines = panel.children.filterIsInstance<Label>().map { it to it.fontScaleX }
        val tooltip = object : Tooltip<Table>(panel, manager) {
            override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int): Boolean {
                if (!showOnClick) return super.touchDown(event, x, y, pointer, button)
                if (!container.hasParent()) {
                    mouseMoved(event, x, y)
                    manager.enter(this)
                    manager.instant()
                }
                return true
            }
            override fun enter(event: InputEvent, x: Float, y: Float, pointer: Int, fromActor: Actor?) {
                super.enter(event, x, y, pointer, fromActor)
                if (pointer == -1) position(event.listenerActor, x, y)
            }
            override fun mouseMoved(event: InputEvent, x: Float, y: Float): Boolean {
                val handled = super.mouseMoved(event, x, y)
                position(event.listenerActor, x, y)
                return handled
            }
            private fun position(target: Actor, x: Float, y: Float) {
                val stage = target.stage ?: return
                val margin = 12f
                val width = minOf(480f, stage.width - margin * 2f)
                val maxHeight = stage.height - margin * 2f
                var factor = 1f
                for (attempt in 0 until 12) {
                    lines.forEach { (label, scale) -> label.setFontScale(scale * factor) }
                    panel.cells.forEach { it.width(width - 32f).padBottom(8f * factor) }
                    panel.invalidateHierarchy()
                    panel.pack()
                    val height = panel.prefHeight + 32f
                    if (height <= maxHeight) break
                    factor *= kotlin.math.sqrt(maxHeight / height) * .98f
                }
                container.width(width).height(panel.prefHeight + 32f)
                container.pack()
                val point = target.localToStageCoordinates(Vector2(x, y))
                val below = point.y - 16f - container.height
                val desiredY = if (below >= margin) below else point.y + 16f
                container.setPosition(
                    (point.x + 16f).coerceIn(margin, maxOf(margin, stage.width - margin - container.width)),
                    desiredY.coerceIn(margin, maxOf(margin, stage.height - margin - container.height)))
                container.validate()
            }
        }
        tooltip.container.apply {
            width(480f).pad(16f)
            touchable = Touchable.disabled
            background = TextureRegionDrawable(TextureRegion(assets.pixel)).tint(Color.valueOf("111D28FA"))
        }
        actor.addListener(tooltip)
    }
}
