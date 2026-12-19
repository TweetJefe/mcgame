package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import game.heroes.HeroType
import model.FigureColor
import model.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.CaptureLosses
import org.mobachess.session.LocalGameSession

class CaptureLossesTest {
    private val knight = """{"id":2,"body":"KNIGHT","side":"BLACK","position":{"row":4,"column":3}}"""
    private val hero = """{"id":1,"body":"PAWN","hero_id":"LESHY","side":"WHITE","position":{"row":3,"column":4}}"""
    private val move = """{"id":1,"kind":"MOVE","turn_number":1,"target_id":2,"actor_id":1,"to_position":{"row":4,"column":3}}"""
    private val counter = """{"id":2,"kind":"COUNTER_CAPTURE","turn_number":1,"target_id":1,"actor_id":2}"""

    private fun state(version: Long, pieces: String, events: String = "", extra: String = "", id: String = "a") =
        ClientGameState.decode(id, version, JsonReader().parse("""{
            "phase":"ACTIVE","viewer_side":"BLACK","active_side":"WHITE","turn_number":1,"move_used":false,
            "pieces":[$pieces],"events":[$events],"clock":{"white_ns":1,"black_ns":1},"outcome":{"finished":false}$extra
        }"""))

    @Test fun moveAndCounterOnceThenResurrectionAndNewMatch() {
        val losses = CaptureLosses()
        val before = state(1, "$hero,$knight")
        val after = state(2, "", "$move,$counter",
            ""","economy":{"history":[{"id":1,"kind":"CAPTURE","turn":1,"victim_id":2}]}""")
        losses.accept(null, before)
        losses.accept(before, after)
        assertEquals(listOf(FigureColor.BLACK, FigureColor.WHITE), losses.pieces.map { it.side })
        assertEquals(HeroType.LESHY, losses.pieces.last().hero)
        assertEquals(mapOf(1L to Position(4,3), 2L to Position(4,3)), losses.takeDepartures())
        losses.accept(after, after)
        assertTrue(losses.takeDepartures().isEmpty())
        val revived = state(3, "", "$move,$counter",
            ""","final":{"births":[{"piece_id":3,"caster_id":7,"corpse_id":2,"born_turn":2,"body":"KNIGHT","square":{"row":1,"column":3}}]}""")
        losses.accept(after, revived)
        assertEquals(1L, losses.pieces.single().id)
        losses.accept(revived, state(4, "", id = "b"))
        assertTrue(losses.pieces.isEmpty())
    }

    @Test fun hiddenAndTemporaryPiecesAreNotLosses() {
        val losses = CaptureLosses()
        val illusion = knight.replace(""""body"""", """"is_illusion":true,"body"""")
        val ward = hero.replace("PAWN", "WARD")
        val first = state(1, "$hero,$knight")
        val hidden = state(2, "")
        losses.accept(first, hidden)
        assertTrue(losses.pieces.isEmpty())
        losses.accept(state(3, "$illusion,$ward"), state(4, "", "$move,$counter"))
        assertTrue(losses.pieces.isEmpty())
        losses.accept(state(5, "$hero,$knight"), state(6, "$hero,$knight", move))
        assertTrue(losses.pieces.isEmpty())
    }

    @Test fun reconnectPreservesLossesAndDoesNotReplayOrInventHistory() {
        val losses = CaptureLosses()
        val before = state(1, "$hero,$knight")
        val after = state(2, hero, move)
        losses.accept(null, before)
        losses.reconnect()
        losses.accept(before, after)
        assertEquals(2L, losses.pieces.single().id)
        assertTrue(losses.takeDepartures().isEmpty())
        losses.reconnect()
        losses.accept(after, after)
        assertEquals(2L, losses.pieces.single().id)
        val fresh = CaptureLosses()
        fresh.accept(null, after)
        assertTrue(fresh.partial)
        assertTrue(fresh.pieces.isEmpty())
    }

    @Test fun localGameUsesRealCaptureSquareAndCountsEachSide() {
        val game = LocalGameSession.preview()
        val losses = CaptureLosses()
        fun play(from: String, to: String) {
            fun pos(s: String) = Position(s[1] - '1', s[0] - 'a')
            assertTrue(game.move(pos(from), pos(to)).isSuccess)
            losses.acceptLocal(game, game.snapshot())
            assertTrue(game.endTurn().isSuccess)
        }
        losses.acceptLocal(game, game.snapshot())
        play("e2", "e4")
        play("d7", "d5")
        play("e4", "d5")
        assertEquals(FigureColor.BLACK, losses.pieces.single().side)
        assertEquals(Position(4,3), losses.takeDepartures().values.single())
        play("d8", "d5")
        assertEquals(setOf(FigureColor.WHITE, FigureColor.BLACK), losses.pieces.map { it.side }.toSet())
    }
}
