package org.mobachess.presentation.animation

import model.Position
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineEvent
import org.mobachess.match.state.OnlinePiece
import org.mobachess.match.state.OnlineSquare

/** События служат только визуализации. Снимки остаются неизменными во время эффектов. */
class OnlineAbilityTimeline {
    data class Leg(val from: OnlineSquare, val to: OnlineSquare, val targetId: Int)
    data class Playing(val event: OnlineEvent, val target: OnlinePiece, val actor: OnlineSquare,
        val landing: OnlineSquare, var age: Float = 0f, val animatedPiece: Boolean = true, val legs: List<Leg> = emptyList(), val resultingPiece: OnlinePiece? = null, val aim: OnlineSquare = landing) {
        val hook get() = event.abilityId == "HOOK" || event.kind == "HOOK"
        val ability get() = visualAbility(event)
        val duration get() = when (ability) { EbisuLuckAnimation.ABILITY -> EbisuLuckAnimation.DURATION; "HOOK" -> EbisuHookPlan.DURATION; "SWALLOW" -> .75f; "TELEPORT" -> LumeshardAnimationArt.TELEPORT_SECONDS; "STEAL" -> 1.8f; "BOUNTY" -> 1.35f; "ARES_REVENGE", "EVOLVE", "CLAY_POT" -> 1.6f; "SPEAR" -> .55f; "GRAPPLE" -> ChronomlinGrapplePlan.DURATION; "YARN" -> YarnLeg.DURATION + (legs.size - 1).coerceAtLeast(0) * YarnLeg.FLIGHT; "CHAIN_LIGHTNING", "THUNDERSTORM" -> .8f + legs.size * .15f; else -> .8f }
        val hookPlan get() = EbisuHookPlan(target.id.toLong(), Position(actor.row, actor.column),
            Position(target.position.row, target.position.column), Position(landing.row, landing.column))
        val slide = BoardSlideAnimation(target.id.toLong(), Position(target.position.row, target.position.column),
            Position(landing.row, landing.column))
    }
    companion object {
        fun visualAbility(event: OnlineEvent): String = when {
            event.effectType == "legacy.ares_revenge" || event.kind == "ARES_REVENGE" || event.cause == "ARES_REVENGE" -> "ARES_REVENGE"
            event.effectType == EbisuLuckAnimation.EFFECT -> EbisuLuckAnimation.ABILITY
            else -> event.abilityId ?: event.effectType ?: event.kind
        }
    }
    data class TerrainPlaying(val event: OnlineEvent, val ability: String, val actor: OnlinePiece?,
        val origin: OnlineSquare?, val destination: OnlineSquare?, val cells: List<OnlineSquare>, var age: Float = 0f, val priorActor: OnlinePiece? = null, val subjects: List<OnlinePiece> = emptyList(), val resultingSubjects: List<OnlinePiece> = emptyList(), val volley: BolotnikVolley? = null) {
        val duration get() = when (ability) {
            ClownIllusionHitAnimation.EFFECT -> ClownIllusionHitAnimation.DURATION
            "INVISIBILITY" -> FaunInvisibilityVisuals.DURATION
            "PLANT_MINE" -> MoleminerMineArt.PLANT_DURATION
            BolotnikArt.VOLLEY -> BolotnikArt.DURATION
            "MUD" -> BolotnikArt.MUD_FLIGHT + BolotnikArt.IMPACT
            "AMBUSH" -> BolotnikAmbushFactory.DURATION
            "DETONATE" -> MoleminerUltimateArt.DURATION
            "BOG_CAPTURE" -> 1.15f
            "legacy.yaga_birth", "legacy.yaga_mature" -> IzbaSummonEffectFactory.DURATION
            "phoenix.egg" -> 1.7f
            "phoenix.hatch", "FOREST", "leshy.wooded" -> 1.8f
            "phoenix.return" -> 1.3f
            "supernova.pull" -> SupernovaPullTimeline.DURATION
            "supernova.shuffle" -> org.mobachess.render.SupernovaShuffleRenderer.DURATION
            "strix.timeSkip" -> 2.2f
            "ILLUSION", "clown.deployed", OnlineClownSplit.EFFECT -> org.mobachess.render.ClownSplitRenderer.DURATION
            "BOX", "shiva.revived", "shiva.rebirth" -> 1.6f
            "strix.rewound", "strix.rewind" -> StrixRewindVisuals.DURATION
            else -> 1f
        }
    }
    private val terrainPlaying = mutableListOf<TerrainPlaying>()
    val terrainActive: List<TerrainPlaying> get() = java.util.List.copyOf(terrainPlaying)
    val busy get() = playing.isNotEmpty() || terrainPlaying.isNotEmpty()
    private var primed = false
    private var matchId: String? = null
    private var version = -1L
    private var highWater = -1L
    private val playing = mutableListOf<Playing>()
    val active: List<Playing> get() = java.util.List.copyOf(playing)
    var startedCount = 0; private set
    fun reset() { primed = false; playing.clear(); terrainPlaying.clear() }
    /** A player taking hold of a box ends its stationary appearance effect. */
    fun finishBoxReveal(pieceId: Int) {
        terrainPlaying.removeAll { it.ability == "BOX" && it.resultingSubjects.any { piece -> piece.id == pieceId } }
    }
    fun accept(before: ClientGameState?, after: ClientGameState) {
        if (!primed || matchId != after.matchId) {
            matchId = after.matchId; version = after.version; highWater = after.events.maxOfOrNull { it.id } ?: -1
            playing.clear(); terrainPlaying.clear(); primed = true; return
        }
        if (after.version <= version) return
        terrainPlaying.removeAll { it.ability == ClownIllusionHitAnimation.EFFECT && !OnlineClownIllusionHit.isCurrent(it, after) }
        terrainPlaying.removeAll { it.ability == OnlineClownSplit.EFFECT && !OnlineClownSplit.isCurrent(it, after) }
        terrainPlaying.removeAll { effect ->
            effect.ability == "BOX" && effect.resultingSubjects.any { subject ->
                val current = after.pieces.firstOrNull { it.id == subject.id }
                current == null || !current.boxed || current.position != subject.position ||
                    after.events.any { it.id > highWater && it.canonicalKind == "MOVE" && it.actorId == subject.id }
            }
        }
        after.events.filter { it.id > highWater }.sortedBy { it.id }.forEach { event ->
            val ability = visualAbility(event)
            if (event.abilityId == "AMBUSH" && event.canonicalKind == "ABILITY_USED" && after.events.any {
                it.id > event.id && it.actorId == event.actorId && it.turnNumber == event.turnNumber && it.effectType == BolotnikArt.VOLLEY
            }) return@forEach
            if (event.effectType == "legacy.bog_capture" && event.effectAttributes.containsKey("volley_sequence")) return@forEach
            if (event.effectType == BolotnikArt.VOLLEY) {
                val volley = BolotnikVolley.read(event,before,after) ?: return@forEach
                val actor = after.pieces.firstOrNull { it.id == event.actorId } ?: before?.pieces?.firstOrNull { it.id == event.actorId }
                terrainPlaying.add(TerrainPlaying(event,BolotnikArt.VOLLEY,actor,volley.origin,volley.destinations.last(),volley.destinations,
                    priorActor = before?.pieces?.firstOrNull { it.id == event.actorId },volley = volley))
                startedCount++; return@forEach
            }
            if (ability == EbisuLuckAnimation.ABILITY && event.effectType != EbisuLuckAnimation.EFFECT) return@forEach
            // The stable first-skill ID also exists in old lotus replays.
            if (ability == "shiva.lotus" && event.canonicalKind == "ABILITY_USED" && after.events
                .dropWhile { it.id <= event.id }.takeWhile { it.canonicalKind != "ABILITY_USED" }
                .any { it.actorId == event.actorId && it.effectType == "shiva.dispelled" }) return@forEach
            // Попытка взятия требует пары MOVE + HIT и обеих видимых фигур; это не самостоятельный эффект.
            if (ability == ClownIllusionHitAnimation.EFFECT || event.kind == "ILLUSION_HIT") {
                OnlineClownIllusionHit.create(event, before, after, after.events.filter { it.id > highWater })?.let { effect ->
                    terrainPlaying.removeAll { old -> old.ability == ClownIllusionHitAnimation.EFFECT &&
                        (old.event.actorId == event.actorId || old.event.targetId == event.targetId) }
                    terrainPlaying.add(effect); startedCount++
                }
                return@forEach
            }
            if (event.effectType == OnlineClownSplit.EFFECT) {
                OnlineClownSplit.create(event, before, after)?.let {
                    terrainPlaying.add(it)
                    startedCount++
                }
                return@forEach
            }
            val terrainAbility = when {
                event.canonicalKind == "ABILITY_USED" && event.abilityId in OnlineFinalEvents.abilities -> event.abilityId
                event.effectType in OnlineFinalEvents.effects -> event.effectType
                event.canonicalKind == "ABILITY_USED" && event.abilityId in OnlineLifeEvents.abilities -> event.abilityId!!.substringAfter('.').uppercase()
                event.effectType in OnlineLifeEvents.effects -> event.effectType
                event.canonicalKind == "ABILITY_USED" && ability in setOf("CLOUD", "INVISIBILITY", "MUD", "AMBUSH", "PLANT_MINE", "DETONATE") -> ability
                event.effectType in setOf("legacy.mine_trigger", "legacy.bog_capture", "legacy.blast_capture", "legacy.blast_death") -> event.effectType!!.removePrefix("legacy.").uppercase()
                else -> null
            }
            if (terrainAbility != null) {
                // A combined snapshot may already contain the first movement of this box.
                if (terrainAbility == "BOX" && after.events.any {
                    it.id > event.id && it.canonicalKind == "MOVE" && it.actorId == event.targetId
                }) return@forEach
                val actor = after.pieces.firstOrNull { it.id == event.actorId }
                    ?: before?.pieces?.firstOrNull { it.id == event.actorId }
                val cells = when (terrainAbility) {
                    "VINE", "leshy.planted" -> OnlineLifeEvents.cells(event).ifEmpty { after.life.vines.filter { it.sourceId == event.actorId && it.castTurn == event.turnNumber.toLong() }.flatMap { it.cells } }
                    "leshy.expired" -> before?.life?.vines?.filter { it !in after.life.vines }?.flatMap { it.cells } ?: emptyList()
                    "CLOUD" -> after.terrain.clouds.filter { it.casterId == event.actorId && it.castTurn == event.turnNumber.toLong() }.flatMap { it.cells }
                    "MUD" -> listOfNotNull(event.to)
                    "AMBUSH" -> after.terrain.mud.filter { it.casterId == event.actorId && it.kind == (if (terrainAbility == "MUD") "MUD" else "AMBUSH") && before?.terrain?.mud?.contains(it) != true }.map { it.square }
                    "DETONATE" -> after.terrain.blasts.filter { it.casterId == event.actorId && it.turn == event.turnNumber.toLong() }.flatMap { it.cells }
                    else -> emptyList()
                }
                val subjectIds = (OnlineLifeEvents.placements(event).map { it.id } + listOfNotNull(event.effectAttributes["victim"]?.toIntOrNull()) +
                    if (terrainAbility in setOf("ILLUSION", "clown.deployed")) listOfNotNull(event.actorId,event.targetId)
                    else if (terrainAbility in setOf("DISPLACE", "BOX", "shiva.dispelled", "strix.rewound", "sunwukong.clone", "sunwukong.cloned")) listOfNotNull(event.targetId)
                    else if (terrainAbility in setOf("sunwukong.shapeshift", "sunwukong.shift", "sunwukong.revert")) listOfNotNull(event.actorId) else emptyList()).distinct()
                // Координаты отсутствующего скрытого исполнителя никогда не восстанавливаются по фигурам.
                if (event.from != null || event.to != null || cells.isNotEmpty()) {
                    terrainPlaying.add(TerrainPlaying(event, terrainAbility, actor, event.from, event.to, java.util.List.copyOf(cells), priorActor = before?.pieces?.firstOrNull { it.id == event.actorId }, subjects = java.util.List.copyOf(subjectIds.mapNotNull { id -> before?.pieces?.firstOrNull { it.id == id } ?: after.pieces.firstOrNull { it.id == id } }), resultingSubjects = java.util.List.copyOf(subjectIds.mapNotNull { id -> after.pieces.firstOrNull { it.id == id } })))
                    startedCount++
                }
                return@forEach
            }
            if (ability !in setOf(EbisuLuckAnimation.ABILITY, "HOOK", "SWALLOW", "LASER", "TELEPORT", "BOUNTY", "STEAL", "SPEAR", "ARES_REVENGE", "CHAIN_LIGHTNING", "THUNDERSTORM", "GRAPPLE", "EVOLVE", "YARN", "CLAY_POT")) return@forEach
            val actorPiece = before?.pieces?.firstOrNull { it.id == event.actorId }
                ?: after.pieces.firstOrNull { it.id == event.actorId } ?: return@forEach
            val actor = event.from ?: actorPiece.position
            val changed = before?.pieces?.firstOrNull { old -> old.id != event.actorId &&
                after.pieces.firstOrNull { it.id == old.id }?.position?.let { it != old.position } == true }
            val target = when (ability) {
                "TELEPORT", "GRAPPLE", "EVOLVE" -> actorPiece
                "SPEAR" -> changed ?: actorPiece
                else -> before?.pieces?.firstOrNull { it.id == event.targetId } ?: actorPiece
            }
            val animated = ability in setOf("HOOK", "SWALLOW", "TELEPORT", "GRAPPLE", "EVOLVE", "CLAY_POT") || (ability == "SPEAR" && changed != null)
            val landing = when (ability) {
                "HOOK", "TELEPORT", "GRAPPLE" -> after.pieces.firstOrNull { it.id == target.id }?.position ?: return@forEach
                "SWALLOW" -> actor
                "SPEAR" -> changed?.let { old -> after.pieces.firstOrNull { it.id == old.id }?.position } ?: event.to ?: actor
                else -> event.to ?: target.position
            }
            if (animated) playing.removeAll { it.animatedPiece && it.target.id == target.id }
            val effects = after.events.dropWhile { it.id <= event.id }.takeWhile { it.canonicalKind != "ABILITY_USED" }
                .filter { it.actorId == event.actorId }
            val hitTypes = when (ability) {
                "THUNDERSTORM" -> setOf("legacy.lightning_capture", "legacy.lightning_discharge")
                "YARN" -> setOf("legacy.yarn_stun")
                else -> setOf("legacy.lightning_hit")
            }
            var from = actor
            val legs = effects.filter { it.effectType in hitTypes }.mapNotNull { hit ->
                hit.to?.let { to -> hit.targetId?.let { id ->
                    Leg(if (ability == "THUNDERSTORM") actor else from, to, id).also { from = to }
                } }
            }
            val reactionDelay = if (ability == "ARES_REVENGE") terrainPlaying.firstOrNull {
                it.event.actorId == event.targetId && it.volley?.deathIndex != null
            }?.volley?.deathIndex?.let(BolotnikArt::landing) ?: 0f else 0f
            playing.add(Playing(event, target, actor, landing, age = -reactionDelay, animatedPiece = animated, legs = java.util.List.copyOf(legs),
                resultingPiece = after.pieces.firstOrNull { it.id == target.id },
                aim = before?.pieces?.firstOrNull { it.id == event.targetId }?.position ?: event.to ?: landing)); startedCount++
        }
        highWater = maxOf(highWater, after.events.maxOfOrNull { it.id } ?: -1); version = after.version
    }
    fun update(delta: Float) {
        terrainPlaying.forEach { it.age += delta.coerceAtLeast(0f) }
        terrainPlaying.removeAll { it.age >= it.duration }
        playing.forEach { it.age += delta.coerceAtLeast(0f) }
        playing.removeAll { it.age >= it.duration }
    }
}
