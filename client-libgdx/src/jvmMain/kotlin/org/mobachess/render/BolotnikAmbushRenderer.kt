package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import game.state.GameSnapshot
import game.terrain.MudCell
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.BolotnikAmbushFactory

class BolotnikAmbushRenderer(assets: GameAssets) {
    private val effect = StationarySpriteEffectRenderer(assets, BolotnikAmbushFactory.PATH, BolotnikAmbushFactory())
    private val texture = assets.texture(BolotnikAmbushFactory.PATH)
    private val frames = TextureRegion.split(texture, texture.width / 4, texture.height / 4).flatMap { it.toList() }
    private val blender = SpriteFrameBlender()
    private val vertices = FloatArray(20)
    private var previous: GameSnapshot? = null
    private var source: Any? = null
    private data class Closing(val square: model.Position, val age: Float = 0f)
    private var closing = emptyList<Closing>()

    fun update(session: Any, state: GameSnapshot, delta: Float) {
        val before = previous
        val reset = source !== session || before == null || state.events().size < before.events().size
        effect.update(session, state, delta)
        closing = if (reset) emptyList() else {
            val captures = state.events().drop(before!!.events().size)
                .filter { it.legacyKind() == game.history.GameEvent.Kind.BOG_CAPTURE }.map { it.actorId() }.toSet()
            closing.map { it.copy(age = it.age + delta.coerceAtLeast(0f)) }.filter { it.age < .9f } +
                before.terrain().cells().filter { (square, cell) -> cell.kind() == MudCell.Kind.AMBUSH &&
                    cell.ownerId() in captures && state.terrain().cells()[square] != cell }.keys.union(effect.effects().filter {
                    it.effect.subjectId in captures && state.terrain().cells()[it.effect.square]?.kind() != MudCell.Kind.AMBUSH
                }.map { it.effect.square }).map { Closing(it) }
        }
        previous = state
        source = session
    }
    fun retainedPieces() = effect.retainedPieces()
    fun drawGround(batch: SpriteBatch, state: GameSnapshot, geometry: BoardGeometry) {
        state.terrain().cells().filter { it.value.kind() == MudCell.Kind.AMBUSH }.forEach { (square, _) ->
            val playing = effect.effects().lastOrNull { it.effect.square == square }
            val frame = playing?.let { it.localAge / it.effect.duration * 15f } ?: 15f
            project(batch, geometry, square, frame, 1f)
        }
        closing.forEach { project(batch, geometry, it.square, 15f * (1f - it.age / .9f),
            ((.9f - it.age) / .1f).coerceIn(0f, 1f)) }
    }
    private fun project(batch: SpriteBatch, geometry: BoardGeometry, square: model.Position, frame: Float, opacity: Float) {
        val f = frame.coerceIn(0f, 15f)
        val index = f.toInt()
        val region = frames[index]
        blender.draw(batch, region, frames[(index + 1).coerceAtMost(15)], f - index) {
            val display = geometry.display(square)
            val left = display.column.toFloat()
            val near = display.row + .18f
            val far = display.row + .82f
            val corners = listOf(geometry.point(left, near), geometry.point(left + 1f, near),
                geometry.point(left + 1f, far), geometry.point(left, far))
            val color = com.badlogic.gdx.graphics.Color.toFloatBits(1f, 1f, 1f, opacity)
            intArrayOf(0, 3, 2, 1).forEachIndexed { i, corner ->
                val p = corners[corner]
                val offset = i * 5
                vertices[offset] = p.x
                vertices[offset + 1] = p.y
                vertices[offset + 2] = color
                vertices[offset + 3] = if (i < 2) region.u else region.u2
                vertices[offset + 4] = if (i == 0 || i == 3) region.v2 else region.v
            }
            batch.draw(region.texture, vertices, 0, vertices.size)
        }
    }
    fun dispose() { effect.dispose(); blender.dispose() }
}
