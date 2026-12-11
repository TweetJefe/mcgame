package org.mobachess.screen.menu

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import org.mobachess.render.UiShapes

/** Геометрические рамки рисуются в логических координатах вместе с кнопкой. */
class MenuDecoration(private val pixel: Texture, private val shapes: UiShapes? = null) {
    companion object {
        val INK = Color.valueOf("121014")
        val IVORY = Color.valueOf("E9D9BE")
        val CORAL = Color.valueOf("D57567")
        val BURGUNDY = Color.valueOf("522631")
        val MUTED = Color.valueOf("AC9A98")
    }
    fun fill(batch: Batch, color: Color, x: Float, y: Float, w: Float, h: Float, alpha: Float = 1f) {
        batch.setColor(color.r,color.g,color.b,alpha)
        if (shapes == null) batch.draw(pixel,x,y,w,h)
        else shapes.draw(batch) { shapes.rectangle(batch, x, y, w, h) }
    }
    fun selection(batch: Batch, x: Float, y: Float, w: Float, h: Float, pressed: Boolean) {
        val saved=batch.packedColor
        for(i in 0 until 32) {
            val t=i/31f
            fill(batch,BURGUNDY,x+i*w/32,y,w/32,h,
                (if(pressed) .98f else .82f)*(1f-t*.75f))
        }
        batch.packedColor=saved
    }
    fun frame(batch: Batch, x: Float, y: Float, w: Float, h: Float, alpha: Float = 1f) {
        val saved=batch.packedColor
        fill(batch,CORAL,x,y,w,1.3f,alpha*.65f)
        fill(batch,CORAL,x,y+h-1.3f,w,1.3f,alpha)
        fill(batch,CORAL,x,y,1.3f,h,alpha)
        fill(batch,CORAL,x+w-1.3f,y,1.3f,h,alpha*.65f)
        for (right in listOf(false,true)) for (top in listOf(false,true)) {
            val cx=if(right) x+w-5f else x+5f
            val cy=if(top) y+h-5f else y+5f
            val sx=if(right) -1f else 1f; val sy=if(top) -1f else 1f
            fill(batch,CORAL,minOf(cx,cx+sx*14f),cy,14f,1.3f,alpha)
            fill(batch,CORAL,cx,minOf(cy,cy+sy*14f),1.3f,14f,alpha)
            fill(batch,CORAL,minOf(cx+sx*5f,cx+sx*9f),cy+sy*5f,4f,1.3f,alpha*.8f)
            fill(batch,CORAL,cx+sx*5f,minOf(cy+sy*5f,cy+sy*9f),1.3f,4f,alpha*.8f)
        }
        batch.packedColor=saved
    }
    fun diamond(batch: Batch, x: Float, y: Float, radius: Float, color: Color, alpha: Float = 1f) {
        val saved=batch.packedColor
        batch.setColor(color.r,color.g,color.b,alpha)
        val length=radius*1.414214f
        for(angle in listOf(45f,135f,225f,315f)) {
            val radians=Math.toRadians((angle-45).toDouble())
            val px=x+kotlin.math.cos(radians).toFloat()*radius
            val py=y+kotlin.math.sin(radians).toFloat()*radius
            batch.draw(pixel,px,py,0f,.65f,length,1.3f,1f,1f,angle+90f,
                0,0,1,1,false,false)
        }
        batch.packedColor=saved
    }
    fun divider(batch: Batch, x: Float, y: Float, w: Float, alpha: Float = 1f, radius: Float = 3.5f) {
        val saved=batch.packedColor
        for(i in 0 until 40) {
            val t=(i+.5f)/40f
            val strength=kotlin.math.sin(Math.PI*t).toFloat()
            fill(batch,CORAL,x+i*w/40,y,w/40,1.2f,alpha*strength*.6f)
        }
        fill(batch,INK,x+w/2-radius-4f,y-2f,radius*2+8f,5f)
        diamond(batch,x+w/2,y+.5f,radius,CORAL,alpha)
        batch.packedColor=saved
    }
    fun panel() = object: BaseDrawable() {
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            val saved=batch.packedColor
            val opacity=batch.color.a
            fill(batch,INK,x,y,width,height,.97f*opacity)
            frame(batch,x,y,width,height,.55f*opacity)
            frame(batch,x+4f,y+4f,width-8f,height-8f,.20f*opacity)
            batch.packedColor=saved
        }
    }
    fun button(fill: Color, line: Color) = object: BaseDrawable() {
        override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
            val saved=batch.packedColor
            val opacity=batch.color.a
            this@MenuDecoration.fill(batch,INK,x,y,width,height,opacity)
            for(i in 0 until 24) {
                val t=i/23f
                this@MenuDecoration.fill(batch,fill,x,y+i*height/24,width,height/24,
                    (.35f+.5f*kotlin.math.sin(Math.PI*t).toFloat())*opacity)
            }
            this@MenuDecoration.fill(batch,line,x,y,width,1.5f,opacity)
            this@MenuDecoration.fill(batch,line,x,y+height-1.5f,width,1.5f,opacity)
            this@MenuDecoration.fill(batch,line,x,y,1.5f,height,opacity)
            this@MenuDecoration.fill(batch,line,x+width-1.5f,y,1.5f,height,opacity)
            batch.packedColor=saved
        }
    }
}
