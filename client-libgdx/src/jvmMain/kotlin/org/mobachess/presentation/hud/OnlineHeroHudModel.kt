package org.mobachess.presentation.hud

import org.mobachess.assets.OnlineSkillIconCatalog
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineAbility
import org.mobachess.match.state.OnlinePiece
import org.mobachess.match.state.OnlineSide
import org.mobachess.presentation.OnlinePieceAppearance

data class OnlineHudSkill(val title: String, val iconPath: String?, val ability: OnlineAbility?, val passive: Boolean)

/** Каждый снимок строится заново: сведения о своей фигуре не переносятся в просмотр врага. */
data class OnlineHeroHudModel(
    val piece: OnlinePiece?, val title: String, val own: Boolean,
    val cooldown: Int?, val ultimateCharge: Int?, val skills: List<OnlineHudSkill>, val inventory: List<String?>
) {
    companion object {
        fun sidebarHeroes(state: ClientGameState?, sandbox: Boolean = false): List<OnlineHeroHudModel> {
            if (state == null) return emptyList()
            fun heroes(side: OnlineSide) = state.pieces.asSequence()
                .filter { it.side == side && it.heroId != null && !OnlinePieceAppearance.isIllusion(state, it) }
                .sortedBy { it.id }
                .map { fromPiece(state, it) }
                .filter { it.skills.isNotEmpty() }
                .toList()

            val own = heroes(state.viewerSide)
            // В редакторе игрок управляет обоими цветами, а viewerSide меняется вместе с ходом.
            if (!sandbox || own.isNotEmpty()) return own
            return heroes(if (state.viewerSide == OnlineSide.WHITE) OnlineSide.BLACK else OnlineSide.WHITE)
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
