package org.mobachess.presentation

import com.badlogic.gdx.math.MathUtils
import model.Position
import org.mobachess.match.state.OnlinePiece
import org.mobachess.match.state.OnlineSquare
import org.mobachess.presentation.animation.PiecePose
import org.mobachess.render.BoardFigureLayout
import org.mobachess.render.BoardGeometry
import org.mobachess.render.Point
import org.mobachess.session.online.OnlineGameSession

/** Под мышью меняется только показ. Ход и его конечная клетка всегда подтверждаются сервером. */
class OnlineBoardDrag(private val session: OnlineGameSession, private val geometry: BoardGeometry) {
    private val visual = PieceDragState()
    private data class Drop(val id: Int,val from: OnlineSquare,val to: OnlineSquare,val version: Long,
                            var pose: PiecePose,val promotion: String?,var request: String?=null,var age: Float=0f)
    private var drop: Drop? = null
    private var held = false
    private var pressedVersion = -1L
    private var source: OnlineSquare? = null
    val pieceId: Int? get() = drop?.id ?: visual.pieceId?.toInt()

    fun begin(piece: OnlinePiece, point: Point): Boolean {
        val state = session.state ?: return false
        if(!session.connected || piece.side != state.viewerSide || state.activeSide != state.viewerSide ||
            !piece.moveAvailable || session.selectedAbility!=null || session.selectedItemSlot!=null || session.destroyingSight || session.movements.active.any { it.piece.id==piece.id }) return false
        cancel(); source = piece.position; pressedVersion = state.version; held = true
        if (piece.boxed) session.visuals.finishBoxReveal(piece.id)
        visual.begin(piece.id.toLong(),point,geometry.anchor(Position(piece.position.row,piece.position.column)))
        return true
    }
    fun move(point: Point) { if(held) visual.move(point) }
    fun isFloating(id: Int) = drop?.id==id || visual.isFloating(id.toLong())
    fun pose(piece: OnlinePiece): PiecePose {
        drop?.takeIf { it.id==piece.id }?.let { return it.pose }
        val home = geometry.anchor(Position(piece.position.row,piece.position.column))
        return PiecePose(visual.anchor(piece.id.toLong(),home),home,visual.rotation(piece.id.toLong()),
            BoardFigureLayout.depth(geometry.display(Position(piece.position.row,piece.position.column)).row.toFloat()))
    }
    fun release(point: Point, destination: OnlineSquare?, promotion: String?): Boolean {
        val id = pieceId ?: return false
        val state = session.state ?: run { cancel(); return false }
        val piece = state.pieces.firstOrNull { it.id==id } ?: run { cancel(); return false }
        visual.move(point); held = false
        if(!visual.release()) return false
        if(destination==null || destination==piece.position || !session.sightPulses.canTargetSquare(destination)) return true
        if(state.version!=pressedVersion || session.selectedPiece!=id) return true
        val pose = pose(piece)
        if(destination in session.targets || session.targetsPending) {
            visual.cancel()
            drop = Drop(id,piece.position,destination,state.version,pose,promotion)
            if(!session.targetsPending) submit()
        }
        return true
    }
    private fun submit() {
        val pending = drop ?: return
        if(pending.to !in session.targets || !session.sightPulses.canTargetSquare(pending.to)) { returnHome(); return }
        pending.request = session.move(pending.to,pending.promotion)
        if(pending.request==null) returnHome()
    }
    private fun returnHome() {
        val pending = drop ?: return
        drop = null
        visual.returnFrom(pending.id.toLong(),pending.pose.anchor,pending.pose.rotation)
    }
    fun update(delta: Float) {
        val state = session.state
        val id = pieceId ?: return
        val piece = state?.pieces?.firstOrNull { it.id==id }
        if(!session.connected || state==null || piece==null || session.sightPulses.pieceAlpha(id)<=0f) { cancel(); return }
        val pending = drop
        if(pending!=null) {
            if(state.version>pending.version) {
                if(piece.position==pending.to) {
                    if(!session.movements.continueDrag(id,pending.from,pending.to,pending.pose)) returnHome()
                    else drop = null
                } else returnHome()
                return
            }
            pending.age += delta.coerceAtLeast(0f)
            val home = geometry.anchor(Position(pending.to.row,pending.to.column))
            val follow = (delta.coerceAtLeast(0f)*20f).coerceIn(0f,1f)
            val target = Point(home.x,home.y+16f)
            pending.pose = pending.pose.copy(anchor=Point(MathUtils.lerp(pending.pose.anchor.x,target.x,follow),
                MathUtils.lerp(pending.pose.anchor.y,target.y,follow)),ground=home)
            if(pending.request==null) {
                if(session.selectedPiece!=id || pending.age>2f) returnHome()
                else if(!session.targetsPending) submit()
            } else if(session.moveReceipt?.let { it.requestId==pending.request && !it.accepted }==true || pending.age>8f) returnHome()
            return
        }
        if(held && (state.version!=pressedVersion || session.selectedPiece!=id || piece.position!=source || !piece.moveAvailable)) { cancel(); return }
        visual.update(delta,geometry.anchor(Position(piece.position.row,piece.position.column)))
    }
    fun cancel() { visual.cancel(); drop=null; held=false; source=null }
}
