package org.mobachess.screen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.Window
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import org.mobachess.assets.GameAssets
import org.mobachess.assets.setUiFontScale
import org.mobachess.screen.menu.ControlAppearance
import org.mobachess.screen.menu.bindCommand
import org.mobachess.screen.menu.bindSelection

/** Модальная поверхность поверх живого матча. Ресурсы принадлежат экрану и GameAssets. */
class MatchMenuView(
    private val assets: GameAssets,
    private val appearance: ControlAppearance,
    private val namePrefix: String,
    private val onResume: () -> Unit,
    private val onSettings: (() -> Unit)? = null,
    private val onLeave: (() -> Unit)? = null,
    private val onReconnect: (() -> Unit)? = null,
    private val onResign: (() -> Unit)? = null,
    private val onPromotion: ((String) -> Unit)? = null,
) : Window("", WindowStyle(assets.font, Color.valueOf("38252B"), null)) {
    private val ink = Color.valueOf("38252B")
    private val muted = Color.valueOf("826C67")
    private val card = Table()
    private var confirmingResign = false
    private var resignEnabled = true
    private var resignButton: TextButton? = null
    private var defaultFocus: Actor? = null
    var promotionBody: String = "QUEEN"
        private set

    init {
        name = "$namePrefix-pause-menu"
        isVisible = false
        isModal = true
        isMovable = false
        isResizable = false
        setFillParent(true)
        titleTable.isVisible = false
        style.stageBackground = fill(Color.valueOf("19141B"), .34f)
        card.background = object : BaseDrawable() {
            override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
                val saved = batch.packedColor
                fun paint(hex: String, px: Float, py: Float, w: Float, h: Float, alpha: Float = 1f) {
                    val color = Color.valueOf(hex)
                    batch.setColor(color.r, color.g, color.b, alpha * this@MatchMenuView.color.a)
                    assets.uiShapes.rectangle(batch, px, py, w, h)
                }
                assets.uiShapes.draw(batch) {
                    paint("171019", x - 8f, y - 10f, width + 16f, height + 12f, .22f)
                    paint("C1A69B", x, y, width, height)
                    paint("F4EBDD", x + 1f, y + 1f, width - 2f, height - 2f)
                    paint("FFF9ED", x + 2f, y + height - 3f, width - 4f, 1f)
                    paint("9F5D62", x + 32f, y + height - 3f, 48f, 3f)
                }
                batch.packedColor = saved
            }
        }
        add(card).width(520f)
        rebuild()
    }

    private fun fill(color: Color, opacity: Float) = object : BaseDrawable() {
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            val saved = batch.packedColor
            batch.setColor(color.r, color.g, color.b, opacity * this@MatchMenuView.color.a)
            batch.draw(assets.pixel, x, y, width, height)
            batch.packedColor = saved
        }
    }

    private fun text(value: String, scale: Float, color: Color = ink) =
        Label(value, Label.LabelStyle(assets.font, color)).apply { setUiFontScale(scale) }

    private fun control(title: String, suffix: String, emphasis: ControlAppearance.Emphasis) =
        TextButton(title, appearance.textButtonStyle(assets.font, emphasis)).apply {
        name = "$namePrefix-$suffix"
        label.setUiFontScale(.79f)
    }

    private fun button(title: String, suffix: String,
                       emphasis: ControlAppearance.Emphasis = ControlAppearance.Emphasis.SECONDARY,
                       action: () -> Unit) = control(title, suffix, emphasis).bindCommand(action)

    private fun selectionButton(title: String, suffix: String, action: () -> Unit) =
        control(title, suffix, ControlAppearance.Emphasis.SECONDARY).bindSelection(action)

    private fun rebuild() {
        card.clearChildren()
        card.pad(32f)
        card.add(text("CURSED GRID  /  МАТЧ", .55f, muted)).left().padBottom(10f).row()
        card.add(text(if (confirmingResign) "Сдаться в матче?" else "Меню матча", 1.12f))
            .left().padBottom(10f).row()
        card.add(text(if (confirmingResign) "Сопернику будет засчитана победа." else
            if (onReconnect != null && onResign != null) "Матч идёт дальше — часы не останавливаются." else "Вернитесь к доске, когда будете готовы.", .64f, muted))
            .left().padBottom(26f).row()
        if (confirmingResign) {
            val cancel = button("Отмена", "resign-cancel") { confirmingResign = false; rebuild(); focusDefault() }
            card.add(cancel).growX().height(52f).padBottom(10f).row()
            card.add(button("Да, сдаться", "resign-confirm", ControlAppearance.Emphasis.DANGER) {
                if (resignEnabled) { confirmingResign = false; onResign?.invoke(); rebuild(); focusDefault() }
            }.apply { isDisabled = !resignEnabled }).growX().height(48f).row()
            defaultFocus = cancel
        } else {
            val resume = button("Продолжить", "pause-close", ControlAppearance.Emphasis.PRIMARY, onResume)
            card.add(resume).growX().height(56f).padBottom(10f).row()
            onSettings?.let { action -> card.add(button("Настройки", "settings", action = action))
                .growX().height(48f).padBottom(10f).row() }
            onPromotion?.let { action ->
                card.add(text("ПРЕВРАЩЕНИЕ ПЕШКИ", .54f, muted)).left().padTop(14f).padBottom(9f).row()
                val choices = Table()
                listOf("QUEEN" to "Ферзь", "ROOK" to "Ладья", "BISHOP" to "Слон", "KNIGHT" to "Конь").forEach { (id, title) ->
                    choices.add(selectionButton(title, "promotion-${id.lowercase()}") {
                        promotionBody = id; action(id); rebuild(); focusDefault("$namePrefix-promotion-${id.lowercase()}")
                    }.apply { isChecked = promotionBody == id; label.setUiFontScale(.68f) })
                        .growX().uniformX().height(42f).padRight(if (id == "KNIGHT") 0f else 6f)
                }
                card.add(choices).growX().padBottom(18f).row()
            }
            onReconnect?.let { action -> card.add(button("Восстановить соединение", "reconnect", action = action))
                .growX().height(46f).padBottom(10f).row() }
            if (onLeave != null || onResign != null) {
                card.add(Table().apply { background = fill(Color.valueOf("CEB9AC"), .7f) }).growX().height(1f).padTop(10f).padBottom(18f).row()
                val other = Table()
                onLeave?.let { other.add(button("В главное меню", "leave-menu", action = it)).growX().height(46f) }
                onResign?.let {
                    resignButton = button("Сдаться…", "resign", ControlAppearance.Emphasis.DANGER) {
                        confirmingResign = true; rebuild(); focusDefault()
                    }.apply { isDisabled = !resignEnabled }
                    other.add(resignButton).width(148f).height(46f).padLeft(if (onLeave != null) 10f else 0f)
                }
                card.add(other).growX().row()
            }
            defaultFocus = resume
        }
        card.add(text("Esc — назад  ·  Tab — выбор  ·  Enter — открыть", .51f, muted))
            .left().padTop(24f).row()
        invalidateHierarchy()
    }

    private fun focusDefault(actorName: String? = null) {
        stage?.keyboardFocus = actorName?.let { findActor<Actor>(it) } ?: defaultFocus
        stage?.scrollFocus = null
    }

    fun open() {
        confirmingResign = false
        rebuild()
        isVisible = true
        toFront()
        focusDefault()
    }

    /** Программное переключение поверхностей не запускает действие «Продолжить». */
    fun close() {
        isVisible = false
        stage?.keyboardFocus = null
        stage?.scrollFocus = null
    }

    fun back() {
        if (confirmingResign) { confirmingResign = false; rebuild(); focusDefault() } else onResume()
    }

    fun refreshResignEnabled(enabled: Boolean) {
        resignEnabled = enabled
        resignButton?.isDisabled = !enabled
        findActor<TextButton>("$namePrefix-resign-confirm")?.isDisabled = !enabled
    }
}
