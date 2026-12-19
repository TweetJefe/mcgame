package org.mobachess.presentation

import game.creation.CreationMechanic
import game.heroes.HeroType
import game.state.GameSnapshot
import game.state.PieceState
import model.FigureColor
import model.Position
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSide
import org.mobachess.session.GameSession

internal data class LostPiece(
    val id: Long, val side: FigureColor, val body: String, val hero: HeroType,
    val heroName: String? = null, val pocketWarrior: Boolean = false
)

/** Только подтверждённые потери. Исчезновение из поля зрения само по себе ничего не означает. */
internal class CaptureLosses {
    private val lost = linkedMapOf<Long, LostPiece>()
    private val departures = linkedMapOf<Long, Position>()
    private var localSession: GameSession? = null
    private var previousLocal: GameSnapshot? = null
    private var resume = false
    var pieces = emptyList<LostPiece>()
        private set
    var partial = false
        private set

    fun reconnect() {
        resume = true
        departures.clear()
    }

    fun takeDepartures(): Map<Long, Position> = departures.toMap().also { departures.clear() }

    private fun publish() {
        departures.keys.retainAll(lost.keys)
        pieces = lost.values.toList()
    }

    fun accept(before: ClientGameState?, after: ClientGameState, sandbox: Boolean = false) {
        val replay = resume
        resume = false
        if (before == null || before.matchId != after.matchId || sandbox && after.pieces.isEmpty()) {
            lost.clear()
            departures.clear()
            partial = !sandbox && (after.turnNumber > 1 || after.events.any { it.targetId != null && it.canonicalKind == "MOVE" })
            publish()
            return
        }
        if (after.version <= before.version) return
        val lastEvent = before.events.maxOfOrNull { it.id } ?: -1L
        val events = after.events.filter { it.id > lastEvent }
        val victims = events.filter {
            it.canonicalKind == "MOVE" || it.kind == "CAPTURE" || it.kind == "COUNTER_CAPTURE"
        }.mapNotNullTo(mutableSetOf()) { it.targetId }
        val lastReward = before.economy.history.maxOfOrNull { it.id } ?: -1L
        after.economy.history.filter { it.id > lastReward && it.kind == "CAPTURE" }
            .mapNotNullTo(victims) { it.victimId }
        val returned = after.pieces.mapTo(mutableSetOf()) { it.id }
        after.final.births.mapNotNullTo(returned) { it.corpseId }
        returned.forEach { lost.remove(it.toLong()) }
        for (id in victims - returned) {
            val piece = before.pieces.firstOrNull { it.id == id } ?: continue
            if (piece.ward || piece.isIllusion || piece.heroId == "ILLUSION" ||
                before.final.illusions.any { it.pieceId == id }) continue
            val side = if (piece.side == OnlineSide.WHITE) FigureColor.WHITE else FigureColor.BLACK
            val hero = HeroType.entries.firstOrNull { it.name == piece.heroId } ?: HeroType.NONE
            val loss = LostPiece(id.toLong(), side, piece.body, hero, piece.heroName, piece.pocketWarrior)
            lost[loss.id] = loss
            // При ответном взятии атакующий успел перейти на другую клетку.
            val square = events.lastOrNull { it.actorId == id && it.canonicalKind == "MOVE" }?.to ?: piece.position
            if (!replay) departures[loss.id] = Position(square.row, square.column)
        }
        publish()
    }

    fun acceptLocal(session: GameSession, state: GameSnapshot) {
        val before = previousLocal?.takeIf { localSession === session && it.version() <= state.version() }
        if (before?.version() == state.version()) return
        localSession = session
        previousLocal = state
        val revived = state.mechanics().get(CreationMechanic.KEY).usedCorpses()
        lost.clear()
        for (piece in state.pieces().values) {
            if (piece.status() != PieceState.Status.CAPTURED || piece.id() in revived ||
                piece.hero() == HeroType.ILLUSION || piece.type().simpleName == "Ward") continue
            lost[piece.id()] = LostPiece(piece.id(), piece.color(), piece.type().simpleName.uppercase(), piece.hero())
            before?.pieces()?.get(piece.id())?.position()?.let { departures[piece.id()] = it }
        }
        publish()
    }
}
