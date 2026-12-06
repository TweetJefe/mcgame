package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import game.heroes.phoenix.PhoenixMechanic
import game.state.GameSnapshot
import game.state.PieceState
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.PiecePose
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.math.cos

/** Полёт и эффект читают одно подтверждённое событие возврата после взятия пешки. */
class PhoenixCaptureRenderer(assets: GameAssets) {
    private data class Flight(val id: Long, val origin: Position, val target: Position,
                              val victim: PieceState?, val age: Float = 0f)
    private var source: Any? = null
    private var previous: GameSnapshot? = null
    private var active = emptyList<Flight>()
    private val texture = assets.texture(PATH)
    private val frames = TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }
    private val blender = SpriteFrameBlender()

    fun update(session: Any, state: GameSnapshot, delta: Float) {
        val before = previous
        if (source !== session || before == null || state.events().size < before.events().size) active = emptyList()
        else {
            active = active.map { it.copy(age = it.age + delta.coerceAtLeast(0f)) }
                .filter { it.age < DURATION && state.pieces()[it.id]?.position() == it.origin } +
                state.events().drop(before.events().size).filter { it.isEffect(PhoenixMechanic.RETURN) }.mapNotNull {
                    val id = it.actorId() ?: return@mapNotNull null
                    val origin = it.to() ?: return@mapNotNull null
                    val target = it.from() ?: return@mapNotNull null
                    val victimId = PhoenixMechanic.RETURN.type().cast(it.effect().data()).victim()
                    Flight(id, origin, target, before.pieces()[victimId]?.placed(target, before.pieces()[victimId]!!.type()))
                }
        }
        source = session
        previous = state
    }

    fun retainedPieces(): List<PieceState> = active.filter { it.age < IMPACT }.mapNotNull { it.victim }.distinctBy { it.id() }

    fun pose(id: Long, geometry: BoardGeometry): PiecePose? = active.lastOrNull { it.id == id }?.let { pose(it, geometry) }

    private fun pose(flight: Flight, geometry: BoardGeometry): PiecePose {
        val returning = flight.age > IMPACT + .08f
        val t = if (returning) ((flight.age - IMPACT - .08f) / (DURATION - IMPACT - .08f)).coerceIn(0f, 1f)
            else (flight.age / IMPACT).coerceIn(0f, 1f)
        val from = if (returning) flight.target else flight.origin
        val to = if (returning) flight.origin else flight.target
        // В обе стороны сначала длинная сторона хода коня: обратный путь идёт через другой угол.
        val vertical = kotlin.math.abs(to.row - from.row) > kotlin.math.abs(to.column - from.column)
        val corner = if (vertical) Position(to.row, from.column) else Position(from.row, to.column)
        val firstLeg = t < 2f / 3f
        val legTime = if (firstLeg) t * 1.5f else (t - 2f / 3f) * 3f
        val u = legTime.coerceIn(0f, 1f)
        val smooth = u * u * (3f - 2f * u)
        val a = geometry.display(if (firstLeg) from else corner)
        val b = geometry.display(if (firstLeg) corner else to)
        val row = a.row + (b.row - a.row) * smooth
        val column = a.column + (b.column - a.column) * smooth
        val ground = geometry.point(column + .5f, row + .26f)
        val depth = 1f - row * .027f
        val lift = sin(t * PI).toFloat() * 30f * depth
        return PiecePose(Point(ground.x, ground.y + lift), ground,
            sin(t * PI).toFloat() * (if (returning) 8f else -8f), depth)
    }

    fun draw(batch: SpriteBatch, geometry: BoardGeometry) {
        val saved = batch.packedColor
        try {
            active.forEach { flight ->
                draw(batch, geometry, flight.origin, flight.target, flight.age)
            }
        } finally { batch.setPackedColor(saved) }
    }

    fun pose(origin: Position, target: Position, age: Float, geometry: BoardGeometry): PiecePose =
        pose(Flight(0, origin, target, null, age), geometry)

    fun draw(batch: SpriteBatch, geometry: BoardGeometry, origin: Position, target: Position, age: Float) {
        val flight = Flight(0, origin, target, null, age)
        val saved = batch.packedColor
        try {
            // Старые участки рисуем первыми: хвост повторяет дугу и гаснет от головы к концу.
            for (sample in 8 downTo 0) {
                val age = flight.age - sample * .025f
                if (age < 0f) continue
                val point = pose(flight.copy(age = age), geometry)
                val earlier = pose(flight.copy(age = (age - .015f).coerceAtLeast(0f)), geometry)
                val later = pose(flight.copy(age = (age + .015f).coerceAtMost(DURATION)), geometry)
                val angle = atan2(later.anchor.y - earlier.anchor.y, later.anchor.x - earlier.anchor.x)
                val rotation = angle * 180f / PI.toFloat() + 45f
                val frame = age / DURATION * 15f
                val index = frame.toInt().coerceIn(0, 15)
                val weight = 1f - sample / 9f
                val size = (65f + 35f * weight) * point.depth
                val fade = minOf((age / .1f).coerceIn(0f, 1f), ((DURATION - flight.age) / .15f).coerceIn(0f, 1f))
                val x = point.anchor.x - cos(angle) * size * .28f
                val y = point.anchor.y + 20f * point.depth - sin(angle) * size * .28f
                batch.setColor(1f, 1f, 1f, fade * weight * weight * .55f)
                blender.draw(batch, frames[index], frames[(index + 1).coerceAtMost(15)], frame - index) {
                    batch.draw(frames[index], x - size / 2f, y - size / 2f,
                        size / 2f, size / 2f, size, size, 1f, 1f, rotation)
                }
            }
        } finally { batch.setPackedColor(saved) }
    }

    fun dispose() = blender.dispose()
    companion object {
        const val PATH = "art/animations/phoenix/phoenix_skill.png"
        private const val IMPACT = .55f
        private const val DURATION = 1.3f
    }
}
