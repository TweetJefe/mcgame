package org.mobachess.render

import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShaderProgram

/** Мягко обрезает модель и её оформление по поверхности доски во время погружения. */
class PieceClipRenderer {
    private var program: ShaderProgram? = null

    fun draw(batch: SpriteBatch, enabled: Boolean, floorY: Float, draw: () -> Unit) {
        if (!enabled) {
            draw()
            return
        }
        val shader = program ?: ShaderProgram(VERTEX, FRAGMENT).also {
            check(it.isCompiled) { it.log }
            program = it
        }
        val previousShader = batch.shader
        batch.flush()
        batch.shader = shader
        shader.setUniformf("u_floorY", floorY)
        shader.setUniformMatrix("u_worldTransform", batch.transformMatrix)
        try {
            draw()
            batch.flush()
        } finally {
            batch.shader = previousShader
        }
    }

    fun dispose() { program?.dispose(); program = null }

    companion object {
        private const val VERTEX = """
            attribute vec4 a_position;
            attribute vec4 a_color;
            attribute vec2 a_texCoord0;
            uniform mat4 u_projTrans;
            uniform mat4 u_worldTransform;
            varying vec4 v_color;
            varying vec2 v_texCoords;
            varying float v_worldY;
            void main() {
                v_color = a_color;
                v_color.a *= 255.0 / 254.0;
                v_texCoords = a_texCoord0;
                v_worldY = (u_worldTransform * a_position).y;
                gl_Position = u_projTrans * a_position;
            }
        """
        private const val FRAGMENT = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            uniform sampler2D u_texture;
            uniform float u_floorY;
            varying vec4 v_color;
            varying vec2 v_texCoords;
            varying float v_worldY;
            void main() {
                vec4 color = v_color * texture2D(u_texture, v_texCoords);
                color.a *= smoothstep(u_floorY, u_floorY + 3.0, v_worldY);
                gl_FragColor = color;
            }
        """
    }
}
