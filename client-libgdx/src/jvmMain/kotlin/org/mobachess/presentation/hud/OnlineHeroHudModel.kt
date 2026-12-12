package org.mobachess.presentation.hud

import game.heroes.HeroType
import org.mobachess.assets.OnlineSkillIconCatalog
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineAbility
import org.mobachess.match.state.OnlinePiece
import org.mobachess.presentation.OnlinePieceAppearance

data class OnlineHudSkill(val title: String, val iconPath: String?, val ability: OnlineAbility?, val passive: Boolean)

/** Каждый снимок строится заново: сведения о своей фигуре не переносятся в просмотр врага. */
data class OnlineHeroHudModel(
    val piece: OnlinePiece?, val title: String, val own: Boolean,
    val cooldown: Int?, val ultimateCharge: Int?, val skills: List<OnlineHudSkill>, val inventory: List<String?>
) {
    companion object {
        fun ownHeroes(state: ClientGameState?): List<OnlineHeroHudModel> {
            if (state == null) return emptyList()
            return state.pieces.asSequence()
                .filter { it.side == state.viewerSide && it.heroId != null }
                .filter { OnlinePieceAppearance.displayed(state, it).heroId != HeroType.ILLUSION.name }
                .sortedBy { it.id }
                .map { fromPiece(state, it) }
                .filter { it.skills.isNotEmpty() }
                .toList()
        }

        fun from(state: ClientGameState?, pieceId: Int?): OnlineHeroHudModel {
            val piece = state?.pieces?.firstOrNull { it.id == pieceId }
                ?: return OnlineHeroHudModel(null, "Выберите фигуру", false, null, null, emptyList(), emptyList())
            return fromPiece(state, piece)
        }

        private fun fromPiece(state: ClientGameState, piece: OnlinePiece): OnlineHeroHudModel {
            val own = piece.side == state.viewerSide
            val privateResources = own && piece.resourcesVisible && piece.heroId != null
            val nativeArt = OnlineSkillIconCatalog.slots(piece.heroId)
            val native = nativeArt.map { art ->
                val ability = art.abilityId?.let { id -> piece.abilities.firstOrNull {
                    !it.borrowed && OnlineSkillIconCatalog.canonical(it.id) == id
                } }
                OnlineHudSkill(ability?.displayName?.takeUnless { it == ability.id || it == ability.id.substringAfter('.').uppercase() }
                    ?: art.title, art.iconPath, ability, art.abilityId == null)
            }
            val represented = native.mapNotNull { it.ability }
            val extra = piece.abilities.filter { it !in represented }.map { ability ->
                val art = OnlineSkillIconCatalog.forAbility(ability.id)
                val title = ability.displayName.takeUnless { it == ability.id || it == ability.id.substringAfter('.').uppercase() }
                    ?: art?.title ?: ability.displayName
                OnlineHudSkill((if (ability.borrowed) "Копия: " else "") + title, art?.iconPath, ability, false)
            }
            val bodyName = mapOf("PAWN" to "Пешка", "KNIGHT" to "Конь", "BISHOP" to "Слон", "ROOK" to "Ладья", "QUEEN" to "Ферзь", "KING" to "Король")
            return OnlineHeroHudModel(piece, piece.heroName ?: piece.heroId ?: bodyName[piece.body] ?: piece.body, own,
                piece.cooldown.takeIf { privateResources }, piece.ultimateCharge.takeIf { privateResources },
                native + extra, state.items.inventory(piece.id)?.slots.orEmpty())
        }
    }
}
