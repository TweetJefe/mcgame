package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import game.heroes.HeroType
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.LightningChargeIndicators

/** Число значков соответствует заряду; разные источники занимают отдельные строки. */
class LightningChargeBadgeRenderer(private val assets: GameAssets) {
    private val icon by lazy { assets.uiSprite(PATH) }

    fun draw(batch: SpriteBatch, x: Float, y: Float, width: Float, height: Float, scale: Float,
             opacity: Float, stacks: List<LightningChargeIndicators.Stack>) {
        if (stacks.isEmpty() || opacity <= 0f || scale <= 0f) return
        val previous = batch.packedColor
        try {
            batch.setColor(1f, 1f, 1f, opacity)
            val iconHeight = 24f * scale
            val iconWidth = iconHeight * icon.regionWidth / icon.regionHeight
            val left = x + width + 4f * scale
            val showSource = stacks.size > 1
            stacks.forEachIndexed { row, stack ->
                val bottom = y + height - iconHeight * .65f - row * 28f * scale
                if (showSource) {
                    val hero = HeroType.entries.firstOrNull { it.name == stack.casterHeroId }
                    hero?.let(assets::heroPortrait)?.let { portrait ->
                        val fit = 14f * scale / maxOf(portrait.regionWidth, portrait.regionHeight)
                        val w = portrait.regionWidth * fit; val h = portrait.regionHeight * fit
                        batch.draw(portrait, left + (14f * scale - w) / 2f, bottom + (iconHeight - h) / 2f, w, h)
                    }
                }
                val start = left + if (showSource) 17f * scale else 0f
                repeat(stack.count) { index ->
                    batch.draw(icon, start + index * (iconWidth + 3f * scale), bottom, iconWidth, iconHeight)
                }
            }
        } finally { batch.packedColor = previous }
    }

    companion object { const val PATH = "art/ui/status/lightning_charge.png" }
}
