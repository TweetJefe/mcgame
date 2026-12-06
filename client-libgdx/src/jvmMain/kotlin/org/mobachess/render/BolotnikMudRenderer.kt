package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.presentation.animation.BolotnikAmbushFactory

/** Постоянное болото использует кадр с водой и ряской из существующего атласа. */
class BolotnikMudRenderer(assets: GameAssets) {
    private val region = assets.texture(BolotnikAmbushFactory.PATH).let {
        TextureRegion.split(it, it.width / 4, it.height / 4)[3][2]
    }
    private val vertices = FloatArray(20)

    fun draw(batch: SpriteBatch, geometry: BoardGeometry, square: Position) {
        val corners = geometry.corners(square)
        val color = Color.WHITE_FLOAT_BITS
        intArrayOf(0, 3, 2, 1).forEachIndexed { index, corner ->
            val point = corners[corner]
            val offset = index * 5
            vertices[offset] = point.x
            vertices[offset + 1] = point.y
            vertices[offset + 2] = color
            vertices[offset + 3] = if (index < 2) region.u else region.u2
            vertices[offset + 4] = if (index == 0 || index == 3) region.v2 else region.v
        }
        batch.draw(region.texture, vertices, 0, vertices.size)
    }
}
