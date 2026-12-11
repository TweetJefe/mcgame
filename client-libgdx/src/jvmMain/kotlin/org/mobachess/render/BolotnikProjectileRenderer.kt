package org.mobachess.render

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils
import model.Position
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.OnlineSquare
import org.mobachess.presentation.animation.BolotnikArt
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import kotlin.math.PI
import kotlin.math.sin

/** Общий рендер броска для обычной грязи и серверной очереди ульты. */
class BolotnikProjectileRenderer(private val assets: GameAssets) {
    private val blender = SpriteFrameBlender()
    private val sheets = mutableMapOf<String,List<TextureRegion>>()
    private val vertices = FloatArray(20)
    private fun position(square: OnlineSquare) = Position(square.row,square.column)
    private fun frames(path: String) = sheets.getOrPut(path) {
        val texture = assets.texture(path)
        val image = Pixmap(Gdx.files.internal(path))
        val width = texture.width / 4; val height = texture.height / 4
        try {
            val regions = (0..15).map { index ->
                val ox = index % 4 * width; val oy = index / 4 * height
                var left = width; var right = -1; var top = height; var bottom = -1
                for (y in 0 until height) for (x in 0 until width) if (image.getPixel(ox+x,oy+y) and 255 > 24) {
                    left = minOf(left,x); right = maxOf(right,x); top = minOf(top,y); bottom = maxOf(bottom,y)
                }
                if (right < left) TextureRegion(texture,ox,oy,width,height)
                else TextureRegion(texture,ox+left,oy+top,right-left+1,bottom-top+1)
            }
            // У воды единая рамка всех кадров: ряска не плавает при смешивании.
            if (path == BolotnikArt.STATIC_PATH) {
                val left = regions.minOf { it.regionX % width }
                val top = regions.minOf { it.regionY % height }
                val right = regions.maxOf { it.regionX % width + it.regionWidth }
                val bottom = regions.maxOf { it.regionY % height + it.regionHeight }
                (0..15).map { TextureRegion(texture,it % 4 * width + left,it / 4 * height + top,right-left,bottom-top) }
            } else regions
        } finally { image.dispose() }
    }
    private fun project(batch: SpriteBatch, geometry: BoardGeometry, square: OnlineSquare, region: TextureRegion) {
        val corners = geometry.corners(position(square))
        intArrayOf(0,3,2,1).forEachIndexed { index, corner ->
            val p = corners[corner]; val offset = index*5
            vertices[offset]=p.x; vertices[offset+1]=p.y; vertices[offset+2]=Color.WHITE_FLOAT_BITS
            vertices[offset+3]=if(index<2) region.u else region.u2
            vertices[offset+4]=if(index==0 || index==3) region.v2 else region.v
        }
        batch.draw(region.texture,vertices,0,vertices.size)
    }
    fun pool(batch: SpriteBatch, geometry: BoardGeometry, square: OnlineSquare, age: Float) {
        val frames = frames(BolotnikArt.STATIC_PATH)
        val t = (age.coerceAtLeast(0f) / 1.8f % 1f) * 16
        val index = t.toInt().coerceIn(0,15)
        blender.draw(batch,frames[index],frames[(index+1)%16],t-index) { project(batch,geometry,square,frames[index]) }
    }
    fun impact(batch: SpriteBatch, geometry: BoardGeometry, square: OnlineSquare, age: Float) {
        if (age < 0f || age >= BolotnikArt.IMPACT) return
        val frames=frames(BolotnikArt.THROW_PATH)
        val index=8+(age/BolotnikArt.IMPACT*8).toInt().coerceIn(0,7)
        project(batch,geometry,square,frames[index])
    }
    fun flight(batch: SpriteBatch, geometry: BoardGeometry, origin: OnlineSquare, target: OnlineSquare, age: Float, high: Boolean) {
        val duration=if(high) BolotnikArt.FLIGHT else BolotnikArt.MUD_FLIGHT
        if(age<0f || age>=duration) return
        val t=age/duration
        val from=geometry.anchor(position(origin)); val to=geometry.anchor(position(target))
        val depth=MathUtils.lerp(BoardEffectLayout.depth(geometry,position(origin)),BoardEffectLayout.depth(geometry,position(target)),t)
        val ground=Point(MathUtils.lerp(from.x,to.x,t),MathUtils.lerp(from.y,to.y,t))
        val height=sin(PI*t).toFloat()*(if(high) 230f else 24f)*depth
        val x=ground.x; val y=ground.y+height+(1f-t)*45f*depth
        val frames=frames(BolotnikArt.THROW_PATH)
        val frame=frames[(t*8).toInt().coerceIn(0,7)]
        val size=74f*depth; val h=size*frame.regionHeight/frame.regionWidth
        val drawWidth = if (to.x < from.x) -size else size
        batch.setColor(1f,1f,1f,1f)
        batch.draw(frame,x-drawWidth/2,y-h/2,drawWidth,h)
        batch.color=Color.WHITE
    }
    fun volleyPieces(batch: SpriteBatch, geometry: BoardGeometry, effect: OnlineAbilityTimeline.TerrainPlaying, pieces: OnlineAbilityRenderer) {
        val volley=effect.volley ?: return
        volley.hits.forEach { hit ->
            if(effect.age < BolotnikArt.landing(hit.index)) hit.victim?.let { pieces.piece(batch,geometry,it) }
        }
        if(volley.deathIndex?.let { effect.age >= BolotnikArt.landing(it) } == true) return
        val actor=effect.priorActor ?: effect.actor ?: return
        pieces.pose(batch,geometry,actor,volley.pose(effect.age,geometry))
    }

    fun dispose() = blender.dispose()
}
