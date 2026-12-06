package org.mobachess

import game.core.Game
import game.heroes.Abilities
import game.heroes.HeroType
import game.heroes.faun.FaunAbility
import game.heroes.moleminer.MoleminerAbility
import model.Figure
import model.FigureColor
import model.Position
import model.figures.Knight
import model.figures.Pawn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectedSkillsTest {
    @Test fun faunCloudAndMoleminerJumpOnlyAcceptEightRaysWithinTheirRange() {
        data class Skill(val hero: HeroType, val body: Class<out Figure>, val ability: Abilities, val range: Int)
        val skills = listOf(Skill(HeroType.FAUN, Knight::class.java, FaunAbility.CLOUD, 2),
            Skill(HeroType.MOLEMINER, Pawn::class.java, MoleminerAbility.DETONATE, 3))
        val origin = Position(3, 3)
        for (skill in skills) for (dr in -skill.range..skill.range) for (dc in -skill.range..skill.range) {
            val game = Game.sandbox()
            assertTrue(game.placeEditorPiece(skill.body, skill.hero, FigureColor.WHITE, origin).isSuccess)
            val target = Position(origin.row + dr, origin.column + dc)
            val ray = dr == 0 || dc == 0 || kotlin.math.abs(dr) == kotlin.math.abs(dc)
            val before = game.snapshot
            assertEquals(ray, game.getAbilityTargets(origin, skill.ability).contains(target))
            assertEquals(before, game.snapshot)
            val result = game.useAbility(game.currentPlayer, origin, target, skill.ability)
            if (ray) assertTrue(result.isSuccess) else {
                assertFalse(result.isSuccess)
                assertEquals(before, game.snapshot)
            }
        }
    }
}
