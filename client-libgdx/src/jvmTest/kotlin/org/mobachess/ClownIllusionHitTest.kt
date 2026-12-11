package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import game.core.Game
import game.heroes.AbilityRequest
import game.heroes.HeroType
import game.heroes.clownganger.ClowngangerAbility
import model.FigureColor
import model.Position
import model.figures.Knight
import model.figures.Rook
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.animation.ClownIllusionHitAnimation
import org.mobachess.presentation.animation.ClownIllusionHitTimeline
import org.mobachess.presentation.animation.OnlineAbilityTimeline
import org.mobachess.render.BoardGeometry

class ClownIllusionHitTest {
    private val origin = Position(7, 5)
    private val target = Position(4, 5)

    @Test fun attackerStrikesThenLiftsAndReturnsForBothBoardOrientations() {
        val animation = ClownIllusionHitAnimation(2, 33, origin, target)
        for (flipped in listOf(false, true)) {
            val geometry = BoardGeometry().apply { this.flipped = flipped }
            assertEquals(geometry.anchor(origin), animation.attackerPose(0f, geometry).anchor)
            assertEquals(geometry.anchor(target), animation.attackerPose(ClownIllusionHitAnimation.STRIKE_SECONDS, geometry).ground)
            val lifted = animation.attackerPose(ClownIllusionHitAnimation.RETURN_START, geometry)
            assertTrue(lifted.anchor.y > lifted.ground.y)
            val returned = animation.attackerPose(ClownIllusionHitAnimation.SMOKE_START, geometry)
            assertEquals(geometry.anchor(origin).x, returned.anchor.x, .001f)
            assertEquals(geometry.anchor(origin).y, returned.anchor.y, .001f)
        }
    }

    @Test fun copyDisappearsAtImpactAndReturnsExactlyAtTheEighthSmokeFrame() {
        val animation = ClownIllusionHitAnimation(2, 33, origin, target)
        assertEquals(1f, animation.illusionOpacity(ClownIllusionHitAnimation.STRIKE_SECONDS - .0001f))
        assertEquals(0f, animation.illusionOpacity(ClownIllusionHitAnimation.STRIKE_SECONDS))
        val eighth = ClownIllusionHitAnimation.SMOKE_START + 7f / 16f * ClownIllusionHitAnimation.SMOKE_SECONDS
        assertEquals(0f, animation.illusionOpacity(eighth - .0001f))
        assertEquals(1f, animation.illusionOpacity(eighth))
        assertEquals(7f, animation.smokeAge(eighth) / ClownIllusionHitAnimation.SMOKE_SECONDS * 16f, .00001f)
    }

    private fun localGame() = Game.sandbox().also { game ->
        check(game.placeEditorPiece(Knight::class.java, HeroType.CLOWNGANGER, FigureColor.WHITE, Position(3, 3)).isSuccess)
        check(game.placeEditorPiece(Rook::class.java, HeroType.NONE, FigureColor.BLACK, origin).isSuccess)
        check(game.useAbility(game.currentPlayer, AbilityRequest(Position(3, 3), ClowngangerAbility.ILLUSION,
            target, Position(5, 4), false)).isSuccess)
    }

    @Test fun realLocalCaptureStartsTheEffectWithoutChangingEitherConfirmedPosition() {
        val game = localGame()
        val before = game.snapshot
        val attacker = before.pieceAt(origin).id()
        val illusion = before.pieceAt(target).id()
        val timeline = ClownIllusionHitTimeline()
        timeline.update(game, before, 0f)
        assertTrue(game.moveFigure(game.currentPlayer, origin, target).isSuccess)
        val confirmed = game.snapshot
        timeline.update(game, confirmed, 0f)
        assertEquals(1, timeline.active.size)
        assertEquals(origin, confirmed.pieces()[attacker]!!.position())
        assertEquals(target, confirmed.pieces()[illusion]!!.position())
        timeline.update(game, confirmed, ClownIllusionHitAnimation.STRIKE_SECONDS)
        assertEquals(0f, timeline.opacity(illusion))
        val age = timeline.active.single().age
        timeline.update(game, confirmed, 0f)
        assertEquals(age, timeline.active.single().age)
        assertEquals(confirmed, game.snapshot)
        timeline.update(Any(), confirmed, 0f)
        assertTrue(timeline.active.isEmpty())
    }

    private fun state(version: Long, viewer: String = "BLACK", events: String = "", movedTarget: Boolean = false): ClientGameState {
        val visibleHero = if (viewer == "BLACK") "CLOWNGANGER" else "ILLUSION"
        return ClientGameState.decode("clown-hit", version, JsonReader().parse("""
            {"phase":"ACTIVE","viewer_side":"$viewer","active_side":"BLACK","turn_number":2,"move_used":true,
             "pieces":[
               {"id":2,"side":"BLACK","body":"ROOK","position":{"row":7,"column":5}},
               {"id":9007,"side":"WHITE","body":"KNIGHT","hero_id":"$visibleHero",
                "is_illusion":${viewer == "WHITE"},"position":{"row":4,"column":${if(movedTarget) 6 else 5}}}],
             "events":[$events],"clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}
        """))
    }

    private val move = """{"id":1,"kind":"MOVE","turn_number":2,"actor_id":2,"target_id":null,
        "from_position":{"row":7,"column":5},"to_position":{"row":4,"column":5}}"""
    private fun hit(source: String = "{\"row\":7,\"column\":5}") = """
        {"id":2,"kind":"ILLUSION_HIT","canonical_kind":"MECHANIC_EFFECT","effect_type":"legacy.illusion_hit",
         "turn_number":2,"actor_id":2,"target_id":9007,"from_position":$source,"to_position":{"row":4,"column":5}}
    """

    @Test fun onlineCaptureWorksForBothViewersWithAnOpaqueDisguisedCopyId() {
        for (viewer in listOf("WHITE", "BLACK")) {
            val before = state(1, viewer)
            val after = state(2, viewer, "$move,${hit()}")
            val timeline = OnlineAbilityTimeline()
            timeline.accept(null, before); timeline.accept(before, after)
            val effect = timeline.terrainActive.single()
            assertEquals(ClownIllusionHitAnimation.EFFECT, effect.ability)
            assertEquals(setOf(2, 9007), effect.resultingSubjects.map { it.id }.toSet())
            assertEquals(ClownIllusionHitAnimation.DURATION, effect.duration)
            timeline.update(.4f)
            timeline.accept(after, after)
            assertEquals(.4f, timeline.terrainActive.single().age)
            assertEquals(1, timeline.startedCount)
            timeline.reset(); timeline.accept(null, after)
            assertTrue(timeline.terrainActive.isEmpty())
        }
    }

    @Test fun spellsAndHiddenCoordinatesDoNotBecomeInventedOrdinaryCaptures() {
        val before = state(1)
        for (events in listOf(hit(), "$move,${hit("null")}")) {
            val timeline = OnlineAbilityTimeline()
            timeline.accept(null, before); timeline.accept(before, state(2, events = events))
            assertTrue(timeline.terrainActive.isEmpty())
        }
    }

    @Test fun aLaterConfirmedMoveCancelsTheOldCopyReveal() {
        val timeline = OnlineAbilityTimeline()
        val before = state(1)
        val after = state(2, events = "$move,${hit()}")
        timeline.accept(null, before); timeline.accept(before, after)
        assertTrue(timeline.busy)
        timeline.accept(after, state(3, events = "$move,${hit()}", movedTarget = true))
        assertTrue(timeline.terrainActive.isEmpty())
    }
}
