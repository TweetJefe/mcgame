package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import game.heroes.leshy.LeshyMechanic
import game.state.GameSnapshot
import game.state.PieceState
import org.mobachess.assets.GameAssets

/** Рост следует срокам эффектов в снимке; при загрузке уже существующие растения зрелые. */
class LeshyEffectRenderer(private val assets: GameAssets) {
    private var session: Any? = null
    private var vines = emptyMap<LeshyMechanic.Vine, Float>()
    private data class Withering(val vine: LeshyMechanic.Vine, val growthAge: Float, val age: Float = 0f)
    private var withering = emptyList<Withering>()
    private var eventCount = 0
    private var trees = emptyMap<LeshyMechanic.Tree, Float>()
    private val blender = SpriteFrameBlender()
    private val vineFrames = frames(VINE_PATH)
    private val treeFrames = frames(TREE_PATH)

    private fun frames(path: String): List<TextureRegion> {
        val texture = assets.texture(path)
        return TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }
    }

    fun update(source: Any, state: GameSnapshot, delta: Float) {
        val loading = session !== source
        val effects = state.mechanics().get(LeshyMechanic.KEY)
        val expired = !loading && state.events().drop(eventCount).any { it.isEffect(LeshyMechanic.EXPIRED) }
        withering = if (loading || state.events().size < eventCount) emptyList() else {
            withering.map { it.copy(age = it.age + delta.coerceAtLeast(0f)) }
                .filter { it.age < WITHER_SECONDS } +
                if (expired) vines.filterKeys { it !in effects.vines() }.map { (vine, age) -> Withering(vine, age) }
                else emptyList()
        }
        eventCount = state.events().size
        vines = effects.vines().associateWith { if (loading) 10f else (vines[it]?.plus(delta.coerceAtLeast(0f)) ?: 0f) }
        trees = effects.trees().values.associateWith { if (loading) 10f else (trees[it]?.plus(delta.coerceAtLeast(0f)) ?: 0f) }
        session = source
    }

    fun drawVines(batch: SpriteBatch, geometry: BoardGeometry) {
        drawWithering(batch, geometry)
        vines.forEach { (vine, age) ->
            vine.cells().forEachIndexed { index, square ->
                val localAge = age - index * .14f
                if (localAge >= 0f) {
                    val depth = 1f - geometry.display(square).row * .027f
                    plant(batch, vineFrames, localAge / 1.25f, geometry.anchor(square), 104f * depth,
                        (localAge / .12f).coerceIn(0f, 1f) * .85f)
                }
            }
        }
    }

    private fun drawWithering(batch: SpriteBatch, geometry: BoardGeometry) {
        withering.forEach { dying ->
            dying.vine.cells().forEachIndexed { index, square ->
                val growth = ((dying.growthAge - index * .14f) / 1.25f).coerceIn(0f, 1f)
                val progress = growth * (1f - dying.age / WITHER_SECONDS).coerceIn(0f, 1f)
                val depth = 1f - geometry.display(square).row * .027f
                plant(batch, vineFrames, progress, geometry.anchor(square), 104f * depth,
                    .85f * ((WITHER_SECONDS - dying.age) / .1f).coerceIn(0f, 1f))
            }
        }
    }

    fun drawTree(batch: SpriteBatch, piece: PieceState, anchor: Point, scale: Float, sizeScale: Float, opacity: Float) {
        val age = trees.entries.firstOrNull { it.key.target() == piece.id() }?.value ?: 10f
        val oldOpacity = (1f - (age - .4f) / .25f).coerceIn(0f, 1f) * opacity
        val saved = batch.packedColor
        try {
            if (oldOpacity > 0f) assets.sprite(piece)?.let { region ->
                val fit = minOf(85f * scale * sizeScale / region.regionWidth,
                    104f * scale * sizeScale * assets.boardHeightRatio(piece) / region.regionHeight)
                batch.setColor(1f, 1f, 1f, oldOpacity)
                batch.draw(region, anchor.x - region.regionWidth * fit * assets.spriteAnchorX(region), anchor.y,
                    region.regionWidth * fit, region.regionHeight * fit)
            }
            plant(batch, treeFrames, age / 1.7f, anchor, 125f * scale * sizeScale,
                opacity * (age / .1f).coerceIn(0f, 1f))
        } finally {
            batch.setPackedColor(saved)
        }
    }

    private fun plant(batch: SpriteBatch, frames: List<TextureRegion>, progress: Float, anchor: Point,
                      size: Float, opacity: Float) {
        val frame = progress.coerceIn(0f, 1f) * 15f
        val index = frame.toInt().coerceIn(0, 15)
        val saved = batch.packedColor
        try {
            batch.setColor(1f, 1f, 1f, opacity)
            blender.draw(batch, frames[index], frames[(index + 1).coerceAtMost(15)], frame - index) {
                batch.draw(frames[index], anchor.x - size / 2f, anchor.y - size * .04f, size, size)
            }
        } finally {
            batch.setPackedColor(saved)
        }
    }

    fun dispose() = blender.dispose()

    companion object {
        private const val WITHER_SECONDS = .45f
        const val VINE_PATH = "art/animations/leshy/leshy_skill.png"
        const val TREE_PATH = "art/animations/leshy/leshy_ult.png"
    }
}
