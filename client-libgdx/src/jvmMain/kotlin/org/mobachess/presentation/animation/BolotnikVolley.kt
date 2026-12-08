package org.mobachess.presentation.animation

import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineEvent
import org.mobachess.match.state.OnlinePiece
import org.mobachess.match.state.OnlineSquare

/** Порядок бросков и взятий приходит из истории сервера, включая промахи. */
object BolotnikArt {
    const val THROW_PATH = "art/animations/bolotnik/bolotnik_throw_animation.png"
    const val STATIC_PATH = "art/animations/bolotnik/boloto_static_animation.png"
    const val VOLLEY = "bolotnik.volley"
    const val FLIGHT = 1.2f
    const val MUD_FLIGHT = .65f
    const val IMPACT = .4f
    const val MOVE = .28f
    const val DURATION = FLIGHT * 2 + IMPACT
    fun launch(index: Int) = index * FLIGHT / 2
    fun landing(index: Int) = launch(index) + FLIGHT
    fun square(value: String?): OnlineSquare? {
        val pair = value?.split(',')?.map { it.toIntOrNull() } ?: return null
        if (pair.size != 2) return null
        val row = pair[0] ?: return null; val column = pair[1] ?: return null
        return if (row in 0..7 && column in 0..7) OnlineSquare(row,column) else null
    }
}

data class BolotnikVolley(val origin: OnlineSquare, val destinations: List<OnlineSquare>, val hits: List<Hit>, val deathIndex: Int? = null) {
    data class Hit(val index: Int, val event: OnlineEvent, val victim: OnlinePiece?)
    fun pose(age: Float, geometry: org.mobachess.render.BoardGeometry): PiecePose {
        fun position(square: OnlineSquare) = model.Position(square.row,square.column)
        fun depth(square: OnlineSquare) = org.mobachess.render.BoardEffectLayout.depth(geometry,position(square))
        var square=origin
        var anchor=geometry.anchor(position(square))
        var scale=depth(square)
        var ground=anchor
        for(hit in hits) {
            val time=age-BolotnikArt.landing(hit.index)
            if(time<0f) break
            val destination=hit.event.to ?: continue
            val from=geometry.anchor(position(square)); val to=geometry.anchor(position(destination))
            val t=(time/BolotnikArt.MOVE).coerceIn(0f,1f)
            val smooth=t*t*(3-2*t)
            ground=org.mobachess.render.Point(from.x+(to.x-from.x)*smooth,from.y+(to.y-from.y)*smooth)
            scale=depth(square)+(depth(destination)-depth(square))*smooth
            anchor=org.mobachess.render.Point(ground.x,ground.y+kotlin.math.sin(kotlin.math.PI*t).toFloat()*48f*scale)
            square=destination
        }
        return PiecePose(anchor,ground,0f,scale)
    }
    companion object {
        fun read(event: OnlineEvent, before: ClientGameState?, after: ClientGameState): BolotnikVolley? {
            val origin = BolotnikArt.square(event.effectAttributes["origin"]) ?: event.from ?: return null
            val destinations = event.effectAttributes["destinations"]?.split(';')?.mapNotNull(BolotnikArt::square) ?: return null
            if (destinations.size != 3 || destinations.distinct().size != 3) return null
            val hits = after.events.filter { it.effectType == "legacy.bog_capture" && it.actorId == event.actorId &&
                it.effectAttributes["volley_sequence"] == event.effectAttributes["volley_sequence"] && it.id > event.id }
                .mapNotNull { hit -> hit.effectAttributes["launch_index"]?.toIntOrNull()?.takeIf { it in 0..2 }?.let {
                    Hit(it,hit,before?.pieces?.firstOrNull { piece -> piece.id == hit.targetId })
                } }.sortedBy { it.index }
            val death = after.events.firstOrNull { it.id > event.id && it.targetId == event.actorId &&
                (it.canonicalKind in setOf("CAPTURE","COUNTER_CAPTURE") || it.kind in setOf("CAPTURE","COUNTER_CAPTURE","ARES_REVENGE") || it.effectType == "legacy.ares_revenge") }
            val deathIndex = if(after.pieces.none { it.id == event.actorId } && death != null)
                hits.filter { it.event.id <= death.id }.lastOrNull()?.index ?: hits.firstOrNull()?.index else null
            return BolotnikVolley(origin,java.util.List.copyOf(destinations),java.util.List.copyOf(hits),deathIndex)
        }
    }
}
