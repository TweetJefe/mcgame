package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import game.heroes.supernova.SupernovaMechanic
import game.state.GameSnapshot
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.PiecePose
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Экранное движение следует подтверждённой перестановке, не меняя позиции партии. */
class SupernovaShuffleRenderer(assets: GameAssets) {
    private data class Playing(val center: Position, val moves: List<SupernovaMechanic.Placement>, val radius: Int, val age: Float = 0f)
    private var source: Any? = null
    private var previous: GameSnapshot? = null
    private var active = emptyList<Playing>()
    private val frames = TextureRegion.split(assets.texture(PATH), assets.texture(PATH).width / 4,
        assets.texture(PATH).height / 4).flatMap { it.toList() }
    private val blender = SpriteFrameBlender()
    private val vertices = FloatArray(20)

    fun update(session: Any, snapshot: GameSnapshot, delta: Float) {
        val before = previous
        if (source !== session || before == null || snapshot.events().size < before.events().size) {
            source = session
            previous = snapshot
            active = emptyList()
            return
        }
        active = active.map { it.copy(age = it.age + delta.coerceAtLeast(0f)) }.filter { it.age < DURATION } +
            snapshot.events().drop(before.events().size).filter { it.isEffect(SupernovaMechanic.SHUFFLE) }.map {
                Playing(it.to(), SupernovaMechanic.SHUFFLE.type().cast(it.effect().data()).placements(), snapshot.heroRules().get(game.heroes.supernova.SupernovaDefinition.INSTANCE).shuffleRadius())
            }
        previous = snapshot
    }

    fun pose(id: Long, destination: Position, geometry: BoardGeometry): PiecePose? {
        val playing = active.lastOrNull { p -> p.moves.any { it.id() == id && it.to() == destination } } ?: return null
        val move = playing.moves.first { it.id() == id }
        val t = ease(((playing.age - .2f) / 1.9f).coerceIn(0f, 1f))
        val center = geometry.display(playing.center)
        val from = geometry.display(move.from())
        val to = geometry.display(move.to())
        val ax = (from.column - center.column).toFloat()
        val ay = (from.row - center.row).toFloat()
        val bx = (to.column - center.column).toFloat()
        val by = (to.row - center.row).toFloat()
        val a = atan2(ay, ax)
        val b = atan2(by, bx)
        val turn = ((b - a) % TAU + TAU) % TAU + TAU
        val angle = a + turn * t
        val radius = hypot(ax, ay) * (1f - t) + hypot(bx, by) * t
        val file = center.column + .5f + cos(angle) * radius
        val rank = center.row + .26f + sin(angle) * radius
        // Точные конечные якоря исключают скачок при снятии анимации.
        val anchor = when (t) {
            0f -> geometry.anchor(move.from())
            1f -> geometry.anchor(move.to())
            else -> geometry.point(file, rank)
        }
        return PiecePose(anchor, anchor, 0f, 1f - (from.row * (1f - t) + to.row * t) * .027f)
    }

    fun draw(batch: SpriteBatch, geometry: BoardGeometry) {
        val saved = batch.packedColor
        try {
            active.forEach { playing ->
                draw(batch, geometry, playing.center, playing.radius, playing.age)
            }
        } finally {
            batch.setPackedColor(saved)
        }
    }

    fun draw(batch: SpriteBatch, geometry: BoardGeometry, center: Position, radius: Int, age: Float) {
        val playing = Playing(center, emptyList(), radius, age)
        val saved = batch.packedColor
        try {
            val progress = (playing.age / DURATION).coerceIn(0f, 1f)
            val frame = progress * 15f
            val index = frame.toInt().coerceIn(0, 14)
            val grow = ease((playing.age / .4f).coerceIn(0f, 1f))
            val close = 1f - ease(((playing.age - 2.1f) / .3f).coerceIn(0f, 1f))
            val radius = (playing.radius + .8f) * grow * close
            val rotation = TAU * ease(progress)
            val c = geometry.display(playing.center)
            val corners = listOf(-1f to -1f, -1f to 1f, 1f to 1f, 1f to -1f).map { (x, y) ->
                geometry.point(c.column + .5f + radius * (x * cos(rotation) - y * sin(rotation)),
                    c.row + .5f + radius * (x * sin(rotation) + y * cos(rotation)))
            }
            blender.draw(batch, frames[index], frames[index + 1], frame - index) {
                project(batch, frames[index], corners, grow * close * .85f)
            }
        } finally { batch.setPackedColor(saved) }
    }

    private fun project(batch: SpriteBatch, region: TextureRegion, corners: List<Point>, opacity: Float) {
        val color = Color.toFloatBits(1f, 1f, 1f, opacity)
        corners.forEachIndexed { index, point ->
            val offset = index * 5
            vertices[offset] = point.x
            vertices[offset + 1] = point.y
            vertices[offset + 2] = color
            vertices[offset + 3] = if (index < 2) region.u else region.u2
            vertices[offset + 4] = if (index == 0 || index == 3) region.v2 else region.v
        }
        batch.draw(region.texture, vertices, 0, vertices.size)
    }

    fun dispose() = blender.dispose()

    companion object {
        const val PATH = "art/animations/supernova/supernova_skill.png"
        const val DURATION = 2.4f
        private const val TAU = (PI * 2).toFloat()
        private fun ease(t: Float) = t * t * t * (t * (t * 6f - 15f) + 10f)
    }
}
