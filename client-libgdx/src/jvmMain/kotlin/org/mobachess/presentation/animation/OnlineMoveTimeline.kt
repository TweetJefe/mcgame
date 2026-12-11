package org.mobachess.presentation.animation

import model.Position
import org.mobachess.render.BoardGeometry
import org.mobachess.render.Point
import org.mobachess.render.BoardFigureLayout
import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.MathUtils
import org.mobachess.presentation.OnlinePieceAppearance
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineEvent
import org.mobachess.match.state.OnlinePiece
import org.mobachess.match.state.OnlineSquare
import java.util.ArrayDeque

/** Перенос обычных фигур обоих игроков только после подтверждения сервера. */
class OnlineMoveTimeline {
    data class Playing(
        val piece: OnlinePiece,
        val from: OnlineSquare,
        val to: OnlineSquare,
        val victims: List<OnlinePiece> = emptyList(),
        var age: Float = 0f,
        val eventId: Long? = null
    ) {
        val slide = BoardSlideAnimation(piece.id.toLong(), Position(from.row,from.column), Position(to.row,to.column))
        val duration get() = slide.duration
        private var dragOrigin: PiecePose? = null
        fun continueDrag(pose: PiecePose) { dragOrigin = pose; age = 0f }
        fun pose(geometry: BoardGeometry): PiecePose {
            val start = dragOrigin ?: return slide.pose(age,geometry)
            val end = geometry.anchor(Position(to.row,to.column))
            val progress = Interpolation.smooth.apply((age/duration).coerceIn(0f,1f))
            fun lerp(a: Point,b: Point) = Point(MathUtils.lerp(a.x,b.x,progress),MathUtils.lerp(a.y,b.y,progress))
            return PiecePose(lerp(start.anchor,end),lerp(start.ground,end),start.rotation*(1f-progress),
                MathUtils.lerp(start.depth,BoardFigureLayout.depth(geometry.display(Position(to.row,to.column)).row.toFloat()),progress))
        }
    }

    private val tracks = linkedMapOf<Int, ArrayDeque<Playing>>()
    private var primed = false
    private var matchId: String? = null
    private var version = -1L
    private var highWater = -1L
    val active: List<Playing> get() = java.util.List.copyOf(tracks.values.map { it.first() })
    val queuedEventIds: Set<Long> get() = tracks.values.flatMapTo(mutableSetOf()) { queue ->
        queue.mapNotNull { it.eventId }
    }
    val busy get() = tracks.isNotEmpty()
    var startedCount = 0; private set

    fun reset() { primed = false; tracks.clear() }

    fun accept(before: ClientGameState?, after: ClientGameState) {
        if (!primed || matchId != after.matchId) {
            tracks.clear(); primed = true; matchId = after.matchId; version = after.version
            highWater = after.events.maxOfOrNull { it.id } ?: -1
            return
        }
        if (after.version <= version) return
        val events = after.events.filter { it.id > highWater }.sortedBy { it.id }
        val moves = events.filter { it.canonicalKind == "MOVE" && it.abilityId == null }
            .groupBy { it.actorId }.values.map { it.last() }
        val actors = moves.mapNotNull { it.actorId }.toSet()
        tracks.entries.removeAll { (id, queue) ->
            val current = after.pieces.firstOrNull { it.id == id }
            val old = before?.pieces?.firstOrNull { it.id == id }
            current == null || id !in actors && (current.position != queue.last().to ||
                current.body != old?.body || current.potted != old.potted ||
                current.boxed != old.boxed || current.tree != old.tree || current.invisible != old.invisible ||
                events.any { it.canonicalKind == "ABILITY_USED" && (it.actorId == id || it.targetId == id) })
        }
        moves.forEach { event ->
            val actor = before?.pieces?.firstOrNull { it.id == event.actorId } ?: return@forEach
            val from = event.from ?: return@forEach
            val to = event.to ?: return@forEach
            val result = after.pieces.firstOrNull { it.id == actor.id }
            // Не восстанавливаем скрытую исходную клетку и не подменяем переносом эффекты героев.
            if (from != actor.position || from == to || result != null && result.position != to) return@forEach
            if (result == null && events.none { it.targetId == actor.id && it.kind in setOf("CAPTURE", "COUNTER_CAPTURE") }) return@forEach
            val victims = before.pieces.filter { it.id == event.targetId && after.pieces.none { current -> current.id == it.id } }
            val appearance = OnlinePieceAppearance.displayed(before, actor).let {
                // BOX and MOVE may arrive together; animate the confirmed box, not its old occupant.
                if (result?.boxed == true) it.copy(boxed = true, boxedThroughTurn = result.boxedThroughTurn) else it
            }
            add(Playing(appearance, from, to, java.util.List.copyOf(victims.map { OnlinePieceAppearance.displayed(before, it) }), eventId = event.id))
            castleRook(actor,event,before,after)?.let(::add)
        }
        highWater = maxOf(highWater, after.events.maxOfOrNull { it.id } ?: -1)
        version = after.version
    }

    fun continueDrag(pieceId: Int, from: OnlineSquare, to: OnlineSquare, pose: PiecePose): Boolean {
        val first = tracks[pieceId]?.firstOrNull() ?: return false
        if(first.from != from || first.to != to) return false
        first.continueDrag(pose)
        return true
    }

    private fun add(playing: Playing) {
        val queue = tracks.getOrPut(playing.piece.id) { ArrayDeque() }
        if (queue.isNotEmpty() && queue.last().to != playing.from) queue.clear()
        queue.addLast(playing)
        startedCount++
    }

    private fun castleRook(actor: OnlinePiece,event: OnlineEvent,before: ClientGameState,after: ClientGameState): Playing? {
        val from = event.from ?: return null
        val to = event.to ?: return null
        if (actor.body != "KING" || from.row != to.row || kotlin.math.abs(from.column-to.column) != 2) return null
        val rookFrom = OnlineSquare(from.row,if(to.column>from.column) 7 else 0)
        val rookTo = OnlineSquare(to.row,to.column + if(to.column>from.column) -1 else 1)
        val rook = before.pieces.firstOrNull { it.side == actor.side && it.body == "ROOK" && it.position == rookFrom } ?: return null
        if (after.pieces.none { it.id == rook.id && it.position == rookTo }) return null
        return Playing(OnlinePieceAppearance.displayed(before,rook),rookFrom,rookTo)
    }

    fun update(delta: Float): List<Playing> {
        if (tracks.isEmpty()) return emptyList()
        val landed = mutableListOf<Playing>()
        tracks.entries.removeAll { (_, queue) ->
            var remaining = delta.coerceAtLeast(0f)
            while (queue.isNotEmpty()) {
                val first = queue.first()
                val used = minOf(remaining,first.duration-first.age)
                first.age += used; remaining -= used
                if (first.age < first.duration) break
                landed.add(queue.removeFirst())
                if (remaining <= 0f) break
            }
            queue.isEmpty()
        }
        return landed
    }
}
