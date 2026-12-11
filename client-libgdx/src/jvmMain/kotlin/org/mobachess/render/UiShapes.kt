package org.mobachess.render

import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.utils.Disposable

/** Контуры UI: аналитическое покрытие края, без сглаживания текста и игровых текстур.
 * Один shader принадлежит GameAssets; Batch сохраняет свой shader, цвет и режим смешивания.
 */
class UiShapes(private val pixel: Texture) : Disposable {
    private val shader = ShaderProgram(VERTEX, FRAGMENT).also {
        check(it.isCompiled) { "UI shape shader: ${it.log}" }
    }

    fun draw(batch: Batch, content: () -> Unit) {
        val previousShader = batch.shader
        val previousColor = batch.packedColor
        batch.shader = shader
        try {
            content()
        } finally {
            batch.shader = previousShader
            batch.packedColor = previousColor
        }
    }

    fun rectangle(batch: Batch, x: Float, y: Float, width: Float, height: Float, radius: Float = 0f) =
        shape(batch, x, y, width, height, radius.coerceAtLeast(0f).coerceAtMost(minOf(width, height) / 2f), 0f)

    fun chamfer(batch: Batch, x: Float, y: Float, width: Float, height: Float, cut: Float) =
        shape(batch, x, y, width, height, 0f, cut.coerceAtLeast(0f).coerceAtMost(minOf(width, height) / 2f))

    fun circle(batch: Batch, centerX: Float, centerY: Float, radius: Float) =
        rectangle(batch, centerX - radius, centerY - radius, radius * 2f, radius * 2f, radius)

    private fun shape(batch: Batch, x: Float, y: Float, width: Float, height: Float, radius: Float, cut: Float) {
        if (width <= 0f || height <= 0f) return
        check(batch.shader === shader) { "UI shapes require UiShapes.draw" }
        // Геометрия включает прозрачный запас: AA виден с обеих сторон исходного контура.
        val padding = 2f
        batch.flush()
        shader.setUniformf("u_size", width, height)
        shader.setUniformf("u_bounds", width + padding * 2f, height + padding * 2f)
        shader.setUniformf("u_radius", radius)
        shader.setUniformf("u_cut", cut)
        batch.draw(pixel, x - padding, y - padding, width + padding * 2f, height + padding * 2f)
    }

    override fun dispose() = shader.dispose()

    private companion object {
        val VERTEX = """
            attribute vec4 a_position;
            attribute vec4 a_color;
            attribute vec2 a_texCoord0;
            uniform mat4 u_projTrans;
            varying vec4 v_color;
            varying vec2 v_texCoords;
            void main() {
                v_color = a_color;
                v_color.a *= 255.0 / 254.0;
                v_texCoords = a_texCoord0;
                gl_Position = u_projTrans * a_position;
            }
        """.trimIndent()
        val FRAGMENT = """
            #ifdef GL_ES
            #extension GL_OES_standard_derivatives : enable
            precision highp float;
            #endif
            uniform sampler2D u_texture;
            uniform vec2 u_size;
            uniform vec2 u_bounds;
            uniform float u_radius;
            uniform float u_cut;
            varying vec4 v_color;
            varying vec2 v_texCoords;
            void main() {
                vec2 q = abs((v_texCoords - 0.5) * u_bounds) - u_size * 0.5;
                vec2 rounded = q + u_radius;
                float distance = length(max(rounded, 0.0)) + min(max(rounded.x, rounded.y), 0.0) - u_radius;
                if (u_cut > 0.0) {
                    distance = max(max(q.x, q.y), (q.x + q.y + u_cut) * 0.70710678);
                }
                // Производные выражены в пикселях текущего framebuffer, включая Retina и FBO.
                float coverage = clamp(0.5 - distance / max(fwidth(distance), 0.0001), 0.0, 1.0);
                gl_FragColor = v_color * texture2D(u_texture, vec2(0.5));
                gl_FragColor.a *= coverage;
            }
        """.trimIndent()
    }
}
