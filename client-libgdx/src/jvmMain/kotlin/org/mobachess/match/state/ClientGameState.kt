package org.mobachess.match.state

import com.badlogic.gdx.utils.JsonValue
import java.util.List.copyOf

enum class OnlineSide { WHITE, BLACK }
data class OnlineSquare(val row: Int, val column: Int)
data class OnlineAbility(val id: String, val displayName: String, val selection: String, val available: Boolean, val code: String, val borrowed: Boolean = false)
data class OnlinePiece(val id: Int, val side: OnlineSide, val body: String, val position: OnlineSquare,
    val heroId: String? = null, val heroName: String? = null, val cooldown: Int = 0,
    val ultimateCharge: Int = 0, val storedPieceId: Int? = null, val abilities: List<OnlineAbility> = emptyList(),
    val blindTurns: Int = 0, val stunnedThroughTurn: Long = -1, val startingColor: Int? = null, val stunned: Boolean = false, val potted: Boolean = false, val invisible: Boolean = false, val silenced: Boolean = false, val resourcesVisible: Boolean = true, val entangled: Boolean = false, val tree: Boolean = false, val protected: Boolean = false, val moveAvailable: Boolean = true, val boxed: Boolean = false, val ward: Boolean = false, val boxedThroughTurn: Long = -1, val isIllusion: Boolean = false, val revealedBySight: Boolean = false, val magicImmune: Boolean = false, val ultimateCost: Int = 0, val publicUltimateReady: Boolean? = null,
    val pocketWarrior: Boolean = false) {
    // Старые снимки без публичного флага используют только собственные ресурсы.
    val ultimateReady: Boolean get() = !isIllusion && (publicUltimateReady
        ?: (resourcesVisible && ultimateCost > 0 && ultimateCharge >= ultimateCost))
}
data class OnlineLightningCharge(val casterId: Int, val targetId: Int, val count: Int, val expiresAfterTurn: Long)
data class OnlineLightningPulse(val casterId: Int, val targetId: Int, val turn: Long, val square: OnlineSquare, val kind: String)
data class OnlineLightning(val charges: List<OnlineLightningCharge> = emptyList(), val pulses: List<OnlineLightningPulse> = emptyList())

data class OnlineMark(val sourceId: Int, val targetId: Int, val expiresAfterTurn: Long)
data class OnlineGoldChange(val id: Long, val turn: Int, val kind: String, val actorId: Int?, val victimId: Int?, val bountyHalves: Int)

data class OnlineEconomy(val whiteHalves: Int, val blackHalves: Int, val marks: List<OnlineMark> = emptyList(), val history: List<OnlineGoldChange> = emptyList())
data class OnlineEvent(val id: Long, val kind: String, val turnNumber: Int, val actorId: Int?, val targetId: Int?,
    val from: OnlineSquare?, val to: OnlineSquare?, val abilityId: String?, val cause: String?, val effectType: String? = null, val canonicalKind: String = kind,
    val effectAttributes: Map<String, String> = emptyMap(), val borrowed: Boolean = false, val copiedAbilityId: String? = null)
data class OnlineCloud(val casterId: Int, val center: OnlineSquare, val castTurn: Long, val expiresAfterTurn: Long, val cells: List<OnlineSquare>)
data class OnlineMud(val casterId: Int, val square: OnlineSquare, val kind: String, val expiresAfterTurn: Long)
data class OnlineMine(val casterId: Int, val square: OnlineSquare, val plantedTurn: Long, val revealed: Boolean = false, val revealedBySight: Boolean = false)
data class OnlineBlast(val casterId: Int, val turn: Long, val landing: OnlineSquare, val corner: OnlineSquare, val size: Int, val cells: List<OnlineSquare>)
data class OnlineTerrain(val clouds: List<OnlineCloud> = emptyList(), val mud: List<OnlineMud> = emptyList(),
    val mines: List<OnlineMine> = emptyList(), val blasts: List<OnlineBlast> = emptyList())

data class OnlineVine(val sourceId: Int, val castTurn: Long, val expiresAfterTurn: Long, val cells: List<OnlineSquare>)
data class OnlineTree(val sourceId: Int, val targetId: Int, val castTurn: Long, val expiresAfterTurn: Long, val square: OnlineSquare)
data class OnlineYaga(val pieceId: Int, val sourceId: Int, val bornTurn: Long, val expiresAfterTurn: Long, val transformed: Boolean)
data class OnlineEgg(val pieceId: Int, val heroId: String, val body: String, val hatchAfterTurn: Long)
data class OnlineLife(val vines: List<OnlineVine> = emptyList(), val trees: List<OnlineTree> = emptyList(),
    val yagas: List<OnlineYaga> = emptyList(), val eggs: List<OnlineEgg> = emptyList())
data class OnlineBorrowedSlot(val pieceId: Int, val abilityId: String, val sourceId: Int, val copiedTurn: Long, val ready: Boolean)
data class OnlineBox(val pieceId: Int, val expiresAfterTurn: Long)
data class OnlineIllusion(val pieceId: Int, val sourceId: Int, val bornAt: OnlineSquare, val bornTurn: Long, val expiresAfterTurn: Long, val extended: Boolean)
data class OnlineTemporaryForm(val pieceId: Int, val originalBody: String, val chosenBody: String, val expiresAfterTurn: Long)
data class OnlineLotus(val pieceId: Int, val sourceId: Int, val castTurn: Long, val expiresAfterTurn: Long, val radius: Int, val square: OnlineSquare, val cells: List<OnlineSquare>)
data class OnlineBirth(val pieceId: Int, val casterId: Int, val corpseId: Int?, val bornTurn: Long, val heroId: String?, val body: String, val square: OnlineSquare)
data class OnlinePendingSkip(val sourceId: Int?, val turn: Long, val side: OnlineSide)
data class OnlineFinal(val borrowedSlots: List<OnlineBorrowedSlot> = emptyList(), val boxes: List<OnlineBox> = emptyList(),
    val illusions: List<OnlineIllusion> = emptyList(), val temporaryForms: List<OnlineTemporaryForm> = emptyList(),
    val lotuses: List<OnlineLotus> = emptyList(), val births: List<OnlineBirth> = emptyList(), val pendingSkip: OnlinePendingSkip? = null)
data class OnlineClock(val whiteNs: Long, val blackNs: Long, val runningSide: OnlineSide?)
data class OnlineOutcome(val finished: Boolean, val winner: OnlineSide?, val reason: String?)

/** Только подтверждённое сервером представление; клиент не исполняет игровые правила. */
class ClientGameState private constructor(
    val matchId: String, val version: Long, val phase: String, val viewerSide: OnlineSide,
    val activeSide: OnlineSide, val turnNumber: Int, val moveUsed: Boolean,
    val pieces: List<OnlinePiece>, val clock: OnlineClock, val outcome: OnlineOutcome,
    val abilityUsed: Boolean, val economy: OnlineEconomy, val events: List<OnlineEvent>, val lightning: OnlineLightning, val terrain: OnlineTerrain, val life: OnlineLife, val final: OnlineFinal, val items: OnlineItems, val checkedSides: Set<OnlineSide>
) {
    internal fun withClock(clock: OnlineClock) = ClientGameState(matchId, version, phase, viewerSide, activeSide, turnNumber, moveUsed, pieces, clock, outcome, abilityUsed, economy, events, lightning, terrain, life, final, items, checkedSides)
    companion object {
        fun decode(matchId: String, version: Long, payload: JsonValue): ClientGameState {
            fun side(value: String?) = value?.let(OnlineSide::valueOf)
            val clock = payload.get("clock")
            val outcome = payload.get("outcome")
            fun square(value: JsonValue?): OnlineSquare? = value?.takeUnless { it.isNull }?.let { OnlineSquare(it.getInt("row"), it.getInt("column")) }
            fun nullableInt(value: JsonValue?, key: String): Int? = value?.get(key)?.takeUnless { it.isNull }?.asInt()
            val events = payload.get("events")?.map { event -> OnlineEvent(event.getLong("id"), event.getString("kind"),
                event.getInt("turn_number"), nullableInt(event, "actor_id"), nullableInt(event, "target_id"),
                square(event.get("from_position")), square(event.get("to_position")), event.getString("ability_id", null), event.getString("cause", null), event.getString("effect_type", null),
                event.getString("canonical_kind", event.getString("kind")), java.util.Map.copyOf(
                    event.get("effect_attributes")?.associate { it.name to it.asString() } ?: emptyMap()), event.getBoolean("borrowed", false), event.getString("copied_ability_id", null)) } ?: emptyList()
            val economy = payload.get("economy")
            val pieces = payload.get("pieces").map { piece ->
                val position = piece.get("position")
                OnlinePiece(piece.getInt("id"), OnlineSide.valueOf(piece.getString("side")), piece.getString("body"),
                    OnlineSquare(position.getInt("row"), position.getInt("column")),
                    piece.getString("hero_id", null), piece.getString("hero_name", null), piece.getInt("cooldown", 0),
                    piece.getInt("ultimate_charge", 0), nullableInt(piece, "stored_piece_id"),
                    copyOf(piece.get("abilities")?.map { OnlineAbility(it.getString("id"), it.getString("display_name"),
                        it.getString("selection"), it.getBoolean("available"), it.getString("code", ""), it.getBoolean("borrowed", false)) } ?: emptyList()), piece.getInt("blind_turns", 0), piece.getLong("stunned_through_turn", -1),
                    nullableInt(piece, "starting_color"), piece.getBoolean("stunned", false), piece.getBoolean("potted", false), piece.getBoolean("invisible", false), piece.getBoolean("silenced", false), piece.getBoolean("resources_visible", true), piece.getBoolean("entangled", false), piece.getBoolean("tree", false), piece.getBoolean("protected", false), piece.getBoolean("move_available", !payload.getBoolean("move_used")), piece.getBoolean("boxed", false), piece.getBoolean("ward", piece.getString("body") == "WARD"), piece.getLong("boxed_through_turn", -1), piece.getBoolean("is_illusion", false), piece.getBoolean("revealed_by_sight", false), piece.getBoolean("magic_immune", false), piece.getInt("ultimate_cost", 0),
                    piece.get("ultimate_ready")?.takeUnless { it.isNull }?.asBoolean(),
                    pocketWarrior = piece.getBoolean("pocket_warrior", false))
            }
            return ClientGameState(matchId, version, payload.getString("phase"),
                OnlineSide.valueOf(payload.getString("viewer_side")), OnlineSide.valueOf(payload.getString("active_side")),
                payload.getInt("turn_number"), payload.getBoolean("move_used"), copyOf(pieces),
                OnlineClock(clock.getLong("white_ns"), clock.getLong("black_ns"), side(clock.getString("running_side", null))),
                OnlineOutcome(outcome.getBoolean("finished"), side(outcome.getString("winner", null)), outcome.getString("reason", null)),
                payload.getBoolean("ability_used", false), OnlineEconomy(economy?.getInt("white_halves", 0) ?: 0,
                    economy?.getInt("black_halves", 0) ?: 0, copyOf(economy?.get("marks")?.map {
                        OnlineMark(it.getInt("source_id"), it.getInt("target_id"), it.getLong("expires_after_turn"))
                    } ?: emptyList()), copyOf(economy?.get("history")?.map {
                        OnlineGoldChange(it.getLong("id", 0), it.getInt("turn"), it.getString("kind"),
                            nullableInt(it, "actor_id"), nullableInt(it, "victim_id"), it.getInt("bounty_halves", 0))
                    } ?: emptyList())), copyOf(events), OnlineLightning(
                    copyOf(payload.get("lightning")?.get("charges")?.map { OnlineLightningCharge(it.getInt("caster_id"),
                        it.getInt("target_id"), it.getInt("count"), it.getLong("expires_after_turn")) } ?: emptyList()),
                    copyOf(payload.get("lightning")?.get("pulses")?.map { OnlineLightningPulse(it.getInt("caster_id"),
                        it.getInt("target_id"), it.getLong("turn"), requireNotNull(square(it.get("square"))), it.getString("kind")) } ?: emptyList())), decodeTerrain(payload.get("terrain")), decodeLife(payload.get("life")), decodeFinal(payload.get("final")), OnlineItems.decode(payload.get("items")),
                    java.util.Set.copyOf(payload.get("checked_sides")?.map { OnlineSide.valueOf(it.asString()) } ?: emptyList()))
        }
        private fun decodeFinal(value: JsonValue?): OnlineFinal {
            fun square(v: JsonValue) = OnlineSquare(v.getInt("row"), v.getInt("column"))
            fun <T> list(key: String, decode: (JsonValue) -> T): List<T> = copyOf(value?.get(key)?.map(decode) ?: emptyList())
            return OnlineFinal(
                list("borrowed_slots") { OnlineBorrowedSlot(it.getInt("piece_id"), it.getString("ability_id"), it.getInt("source_id"), it.getLong("copied_turn"), it.getBoolean("ready")) },
                list("boxes") { OnlineBox(it.getInt("piece_id"), it.getLong("expires_after_turn")) },
                list("illusions") { OnlineIllusion(it.getInt("piece_id"), it.getInt("source_id"), square(it.get("born_at")), it.getLong("born_turn"), it.getLong("expires_after_turn"), it.getBoolean("extended")) },
                list("temporary_forms") { OnlineTemporaryForm(it.getInt("piece_id"), it.getString("original_body"), it.getString("chosen_body"), it.getLong("expires_after_turn")) },
                list("lotuses") { OnlineLotus(it.getInt("piece_id"), it.getInt("source_id"), it.getLong("cast_turn"), it.getLong("expires_after_turn"), it.getInt("radius"), square(it.get("square")), copyOf(it.get("cells").map(::square))) },
                list("births") { OnlineBirth(it.getInt("piece_id"), it.getInt("caster_id"), it.get("corpse_id")?.takeUnless { value -> value.isNull }?.asInt(), it.getLong("born_turn"), it.getString("hero_id", null), it.getString("body"), square(it.get("square"))) },
                value?.get("pending_skip")?.takeUnless { it.isNull }?.let { OnlinePendingSkip(it.get("source_id")?.takeUnless { it.isNull }?.asInt(), it.getLong("turn"), OnlineSide.valueOf(it.getString("side"))) })
        }
        private fun decodeLife(value: JsonValue?): OnlineLife {
            fun square(v: JsonValue) = OnlineSquare(v.getInt("row"), v.getInt("column"))
            return OnlineLife(
                copyOf(value?.get("vines")?.map { OnlineVine(it.getInt("source_id"), it.getLong("cast_turn"), it.getLong("expires_after_turn"), copyOf(it.get("cells").map(::square))) } ?: emptyList()),
                copyOf(value?.get("trees")?.map { OnlineTree(it.getInt("source_id"), it.getInt("target_id"), it.getLong("cast_turn"), it.getLong("expires_after_turn"), square(it.get("square"))) } ?: emptyList()),
                copyOf(value?.get("yagas")?.map { OnlineYaga(it.getInt("piece_id"), it.getInt("source_id"), it.getLong("born_turn"), it.getLong("expires_after_turn"), it.getBoolean("transformed")) } ?: emptyList()),
                copyOf(value?.get("eggs")?.map { OnlineEgg(it.getInt("piece_id"), it.getString("hero_id"), it.getString("body"), it.getLong("hatch_after_turn")) } ?: emptyList()))
        }
        private fun decodeTerrain(value: JsonValue?): OnlineTerrain {
            fun square(v: JsonValue) = OnlineSquare(v.getInt("row"), v.getInt("column"))
            fun cells(v: JsonValue) = copyOf(v.get("cells")?.map(::square) ?: emptyList())
            return OnlineTerrain(
                copyOf(value?.get("clouds")?.map { OnlineCloud(it.getInt("caster_id"), square(it.get("center")),
                    it.getLong("cast_turn"), it.getLong("expires_after_turn"), cells(it)) } ?: emptyList()),
                copyOf(value?.get("mud")?.map { OnlineMud(it.getInt("caster_id"), square(it.get("square")),
                    it.getString("kind"), it.getLong("expires_after_turn")) } ?: emptyList()),
                copyOf(value?.get("mines")?.map { OnlineMine(it.getInt("caster_id"), square(it.get("square")), it.getLong("planted_turn"), it.getBoolean("revealed", false), it.getBoolean("revealed_by_sight", false)) } ?: emptyList()),
                copyOf(value?.get("blasts")?.map { OnlineBlast(it.getInt("caster_id"), it.getLong("turn"), square(it.get("landing")),
                    square(it.get("corner")), it.getInt("size"), cells(it)) } ?: emptyList()))
        }
    }
}

data class SnapshotUpdate(val state: ClientGameState, val boardChanged: Boolean)
object ClientStateReducer {
    fun apply(current: ClientGameState?, incoming: ClientGameState): SnapshotUpdate {
        if (current != null && current.matchId == incoming.matchId) {
            if (incoming.version < current.version) return SnapshotUpdate(current, false)
            // Одинаковая версия обновляет только часы, без повторного движения фигур.
            if (incoming.version == current.version) return SnapshotUpdate(current.withClock(incoming.clock), false)
        }
        return SnapshotUpdate(incoming, current?.pieces != incoming.pieces)
    }
}
