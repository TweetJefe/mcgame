package org.mobachess.presentation.hud

import org.mobachess.assets.OnlineSkillIconCatalog
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineAbility
import org.mobachess.match.state.OnlinePiece

data class OnlineHudSkill(val slot: Int, val title: String, val iconPath: String?, val ability: OnlineAbility?, val passive: Boolean)

/** Каждый снимок строится заново: сведения о своей фигуре не переносятся в просмотр врага. */
data class OnlineHeroHudModel(
    val piece: OnlinePiece?, val title: String, val own: Boolean,
    val cooldown: Int?, val ultimateCharge: Int?, val skills: List<OnlineHudSkill>, val inventory: List<String?>
) {
    companion object {
        fun from(state: ClientGameState?, pieceId: Int?): OnlineHeroHudModel {
            val piece = state?.pieces?.firstOrNull { it.id == pieceId }
                ?: return OnlineHeroHudModel(null, "Выберите фигуру", false, null, null, emptyList(), emptyList())
            val own = piece.side == state.viewerSide
            val privateResources = own && piece.resourcesVisible && piece.heroId != null
            val nativeArt = OnlineSkillIconCatalog.slots(piece.heroId)
            val native = nativeArt.mapNotNull { art ->
                val ability = art.abilityId?.let { id -> piece.abilities.firstOrNull {
                    !it.borrowed && OnlineSkillIconCatalog.canonical(it.id) == id
                } }
                // Старые партии передают Бабу-ягу без активной способности.
                if (art.requiresServerAbility && ability == null) return@mapNotNull null
                OnlineHudSkill(art.slot, ability?.displayName?.takeUnless { it == ability.id || it == ability.id.substringAfter('.').uppercase() }
                    ?: art.title, art.iconPath, ability, art.abilityId == null)
            }
            val represented = native.mapNotNull { it.ability }
            val firstExtra = (native.maxOfOrNull { it.slot } ?: -1) + 1
            val extra = piece.abilities.filter { it !in represented }.mapIndexed { index, ability ->
                val art = OnlineSkillIconCatalog.forAbility(ability.id)
                val title = ability.displayName.takeUnless { it == ability.id || it == ability.id.substringAfter('.').uppercase() }
                    ?: art?.title ?: ability.displayName
                OnlineHudSkill(firstExtra + index, (if (ability.borrowed) "Копия: " else "") + title, art?.iconPath, ability, false)
            }
            val bodyName = mapOf("PAWN" to "Пешка", "KNIGHT" to "Конь", "BISHOP" to "Слон", "ROOK" to "Ладья", "QUEEN" to "Ферзь", "KING" to "Король")
            return OnlineHeroHudModel(piece, piece.heroName ?: piece.heroId ?: bodyName[piece.body] ?: piece.body, own,
                piece.cooldown.takeIf { privateResources }, piece.ultimateCharge.takeIf { privateResources },
                native + extra, state.items.inventory(piece.id)?.slots.orEmpty())
        }
    }
}
