package org.mobachess.match.state

import com.badlogic.gdx.utils.JsonValue
import java.util.List.copyOf

/** Снимок драфта имеет свою ревизию и не содержит игровую доску или локальные правила выбора. */
enum class OnlineDraftPhase { SELECTION, PREPARATION, COMPLETE }
enum class OnlineDraftActionKind { BAN, PICK }
data class OnlineDraftExpected(val side: OnlineSide, val kind: OnlineDraftActionKind)
data class OnlineDraftHero(val id: String, val displayName: String, val role: String)
data class OnlineDraftAssignment(val heroId: String, val side: OnlineSide, val square: OnlineSquare)
data class OnlineDraftAction(val index: Int, val side: OnlineSide, val kind: OnlineDraftActionKind,
    val heroId: String, val automatic: Boolean, val elapsedMs: Long)
data class OnlineDraftClocks(val actionMs: Long, val reserveMs: Map<OnlineSide, Long>, val preparationMs: Long)

class ClientDraftState private constructor(
    val matchId: String, val version: Long, val phase: OnlineDraftPhase, val step: Int, val viewerSide: OnlineSide,
    val expected: OnlineDraftExpected?, val catalog: List<OnlineDraftHero>, val quotas: Map<String, Int>,
    val order: List<OnlineDraftExpected>, val bans: List<String>, val rosters: Map<OnlineSide, List<String>>,
    val availableHeroes: List<String>, val assignments: List<OnlineDraftAssignment>,
    val placementTargets: Map<String, List<OnlineSquare>>, val clocks: OnlineDraftClocks, val actions: List<OnlineDraftAction>,
    val resignCountsAsLoss: Boolean
) {
    internal fun withClocks(clocks: OnlineDraftClocks) = ClientDraftState(matchId, version, phase, step, viewerSide,
        expected, catalog, quotas, order, bans, rosters, availableHeroes, assignments, placementTargets, clocks, actions, resignCountsAsLoss)
    companion object {
        fun decode(matchId: String, version: Long, payload: JsonValue): ClientDraftState {
            fun side(value: String) = OnlineSide.valueOf(value)
            fun expected(v: JsonValue) = OnlineDraftExpected(side(v.getString("side")), OnlineDraftActionKind.valueOf(v.getString("kind")))
            fun square(v: JsonValue) = OnlineSquare(v.getInt("row"), v.getInt("column"))
            val clock = payload.get("clocks")
            val phase = OnlineDraftPhase.valueOf(payload.getString("phase"))
            val viewerSide = side(payload.getString("viewer_side"))
            return ClientDraftState(matchId, version, phase, payload.getInt("step"),
                viewerSide, payload.get("expected")?.takeUnless { it.isNull }?.let(::expected),
                copyOf(payload.get("catalog").map { OnlineDraftHero(it.getString("id"), it.getString("display_name"), it.getString("role")) }),
                java.util.Map.copyOf(payload.get("quotas").associate { it.name to it.asInt() }),
                copyOf(payload.get("order").map(::expected)), copyOf(payload.get("bans").map { it.asString() }),
                java.util.Map.copyOf(payload.get("rosters").associate { side(it.name) to copyOf(it.map { id -> id.asString() }) }),
                copyOf(payload.get("available_heroes").map { it.asString() }),
                copyOf(payload.get("assignments").filter {
                    phase != OnlineDraftPhase.PREPARATION || side(it.getString("side")) == viewerSide
                }.map { OnlineDraftAssignment(it.getString("hero_id"), side(it.getString("side")), square(it.get("square"))) }),
                java.util.Map.copyOf(payload.get("placement_targets").associate { it.name to copyOf(it.map(::square)) }),
                OnlineDraftClocks(clock.getLong("action_ms"), java.util.Map.copyOf(clock.get("reserve_ms").associate { side(it.name) to it.asLong() }), clock.getLong("preparation_ms")),
                copyOf(payload.get("actions").map { OnlineDraftAction(it.getInt("index"), side(it.getString("side")), OnlineDraftActionKind.valueOf(it.getString("kind")), it.getString("hero_id"), it.getBoolean("automatic"), it.getLong("elapsed_ms")) }),
                payload.getBoolean("resign_counts_as_loss", false))
        }
    }
}
object ClientDraftReducer {
    fun apply(current: ClientDraftState?, incoming: ClientDraftState): ClientDraftState {
        if (current != null && current.matchId == incoming.matchId) {
            if (incoming.version < current.version) return current
            if (incoming.version == current.version) return current.withClocks(incoming.clocks)
        }
        return incoming
    }
}
