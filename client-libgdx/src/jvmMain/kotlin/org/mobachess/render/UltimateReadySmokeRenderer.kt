package org.mobachess.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.utils.Disposable
import org.mobachess.assets.GameAssets
import org.mobachess.assets.UltimateReadySmokeCatalog
import org.mobachess.assets.UltimateReadySmokeStyle

/** Цикл у основания модели: плавная смена кадров и растворение дыма по высоте. */
class UltimateReadySmokeRenderer(private val assets: GameAssets) : Disposable {
    private val sheets = mutableMapOf<String, List<TextureRegion>>()
    private val blender = SpriteFrameBlender()
    // Светлая основа сохраняет цвет тонирования: оранжевый дым не уходит в бурый.
    private val monochromeBlender = SpriteFrameBlender(monochrome = true, brightness = 2f)
    private val vertices = FloatArray(40)

    fun draw(batch: SpriteBatch, heroId: String?, age: Float, x: Float, y: Float,
             width: Float, height: Float, opacity: Float): Boolean {
        val style = UltimateReadySmokeCatalog.forModel(heroId) ?: return false
        val frames = sheets.getOrPut(style.path) { loadFrames(style) }
        val position = age.coerceAtLeast(0f) * style.framesPerSecond
        val index = position.toInt() % frames.size
        val current = frames[index]
        val next = frames[(index + 1) % frames.size]
        val alpha = opacity * style.opacity * (age / .3f).coerceIn(0f, 1f)
        val effectWidth = width * style.widthRatio
        val effectHeight = height * style.heightRatio
        val left = x + (width - effectWidth) / 2f
        val bottom = y + height * style.baseRatio
        val lower = Color(style.red, style.green, style.blue, alpha).toFloatBits()
        val upper = Color(style.red, style.green, style.blue, 0f).toFloatBits()
        fun vertex(index: Int, px: Float, py: Float, u: Float, v: Float, color: Float) {
            val offset = index * 5
            vertices[offset] = px; vertices[offset + 1] = py
            vertices[offset + 2] = color; vertices[offset + 3] = u; vertices[offset + 4] = v
        }
        // Плотная нижняя часть покрывает постамент; растворяются только верхние струи.
        val middleY = bottom + effectHeight * .65f
        val middleV = current.v2 + (current.v - current.v2) * .4f
        vertex(0, left, bottom, current.u, current.v2, lower)
        vertex(1, left, middleY, current.u, middleV, lower)
        vertex(2, left + effectWidth, middleY, current.u2, middleV, lower)
        vertex(3, left + effectWidth, bottom, current.u2, current.v2, lower)
        vertex(4, left, middleY, current.u, middleV, lower)
        vertex(5, left, bottom + effectHeight, current.u, current.v, upper)
        vertex(6, left + effectWidth, bottom + effectHeight, current.u2, current.v, upper)
        vertex(7, left + effectWidth, middleY, current.u2, middleV, lower)
        val frameBlender = if (style.monochrome) monochromeBlender else blender
        frameBlender.draw(batch, current, next, position - position.toInt()) {
            batch.draw(current.texture, vertices, 0, vertices.size)
        }
        return true
    }

    private fun loadFrames(style: UltimateReadySmokeStyle): List<TextureRegion> {
        val texture = assets.texture(style.path)
        require(texture.width % 4 == 0 && texture.height % 4 == 0) { "Smoke sheet must contain 4×4 frames" }
        val width = texture.width / 4
        val height = texture.height / 4
        // Единый вырез сохраняет общую базовую линию и прозрачные поля всех кадров.
        return (0 until 16).map { index ->
            TextureRegion(texture, (index % 4) * width + (width * .08f).toInt(),
                (index / 4) * height + (height * .5f).toInt(),
                (width * .84f).toInt(), (height * .45f).toInt())
        }
    }

    override fun dispose() { blender.dispose(); monochromeBlender.dispose() }
}
