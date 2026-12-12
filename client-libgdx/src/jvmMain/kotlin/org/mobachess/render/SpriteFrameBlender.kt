package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.utils.Disposable

/** Смешивает соседние кадры одним проходом, сохраняя прозрачность и яркость общих участков. */
class SpriteFrameBlender(
    private val monochrome: Boolean = false,
    private val brightness: Float = 1f
) : Disposable {
    private var program: ShaderProgram? = null

    fun draw(batch: SpriteBatch, current: TextureRegion, next: TextureRegion, blend: Float, draw: () -> Unit) {
        if (!monochrome && brightness == 1f && (current === next || blend <= 0f)) {
            draw()
            return
        }
        val shader = program ?: ShaderProgram(VERTEX, FRAGMENT).also {
            check(it.isCompiled) { "Sprite frame shader: ${it.log}" }
            program = it
        }
        val previousShader = batch.shader
        batch.flush()
        batch.shader = shader
        shader.setUniformf("u_frameOffset", next.u - current.u, next.v - current.v)
        shader.setUniformf("u_frameBlend", blend.coerceIn(0f, 1f))
        shader.setUniformf("u_monochrome", if (monochrome) 1f else 0f)
        shader.setUniformf("u_brightness", brightness)
        try {
            draw()
            batch.flush()
        } finally {
            batch.shader = previousShader
        }
    }

    override fun dispose() {
        program?.dispose()
        program = null
    }

    companion object {
        private const val VERTEX = """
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
        """
        private const val FRAGMENT = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying vec4 v_color;
            varying vec2 v_texCoords;
            uniform sampler2D u_texture;
            uniform vec2 u_frameOffset;
            uniform float u_frameBlend;
            uniform float u_monochrome;
            uniform float u_brightness;
            void main() {
                vec4 first = texture2D(u_texture, v_texCoords);
                vec4 second = texture2D(u_texture, v_texCoords + u_frameOffset);
                float alpha = mix(first.a, second.a, u_frameBlend);
                vec3 premultiplied = mix(first.rgb * first.a, second.rgb * second.a, u_frameBlend);
                vec3 color = alpha > 0.00001 ? premultiplied / alpha : vec3(0.0);
                float luminance = dot(color, vec3(0.299, 0.587, 0.114));
                color = mix(color, vec3(luminance), u_monochrome);
                gl_FragColor = v_color * vec4(color * u_brightness, alpha);
            }
        """
    }
}
