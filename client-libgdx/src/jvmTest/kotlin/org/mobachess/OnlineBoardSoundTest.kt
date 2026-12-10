package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mobachess.audio.BoardSound
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.OnlineSquare
import org.mobachess.presentation.animation.OnlineBoardSoundTimeline
import org.mobachess.presentation.animation.OnlineMoveTimeline
import org.mobachess.presentation.animation.PiecePose
import org.mobachess.render.Point

class OnlineBoardSoundTest {
    private val movements = OnlineMoveTimeline()
    private val sounds = OnlineBoardSoundTimeline()
    private var previous: ClientGameState? = null

    private fun piece(id: Int, column: Int, side: String = "WHITE", body: String = "PAWN") =
        """{"id":$id,"body":"$body","side":"$side","position":{"row":2,"column":$column}}"""

    private fun move(id: Int, actor: Int, from: Int, to: Int) =
        """{"id":$id,"kind":"MOVE","turn_number":1,"actor_id":$actor,
           "from_position":{"row":2,"column":$from},"to_position":{"row":2,"column":$to}}"""

    private fun snapshot(
        version: Long, pieces: List<String>, events: List<String> = emptyList(),
        checked: Boolean = false, outcome: String? = null, turn: Int = 1, match: String = "game"
    ) {
        val payload = JsonReader().parse("""
            {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":$turn,
             "move_used":false,"pieces":[${pieces.joinToString()}],"events":[${events.joinToString()}],
             "checked_sides":[${if (checked) "\"BLACK\"" else ""}],
             "clock":{"white_ns":100,"black_ns":100},
             "outcome":{"finished":${outcome != null},"reason":${outcome?.let { "\"$it\"" } ?: "null"}}}
        """)
        val next = ClientGameState.decode(match, version, payload)
        movements.accept(previous, next)
        sounds.accept(previous, next, movements)
        previous = next
    }

    private fun advance(delta: Float, effectsBusy: Boolean = false) =
        sounds.update(movements.update(delta), movements, effectsBusy)

    @Test fun queuedMovesPlayAtTheirOwnLandingsForBothSides() {
        for (side in listOf("WHITE", "BLACK")) {
            movements.reset()
            sounds.reset()
            snapshot(1, listOf(piece(1, 1, side)))
            val first = move(4, 1, 1, 2)
            val second = move(7, 1, 2, 3)
            snapshot(2, listOf(piece(1, 2, side)), listOf(first))
            assertTrue(advance(.2f).isEmpty())
            snapshot(3, listOf(piece(1, 3, side)), listOf(first, second), checked = true)
            snapshot(3, listOf(piece(1, 3, side)), listOf(first, second), checked = true)
            assertEquals(listOf(BoardSound.MOVE), advance(.26f))
            assertTrue(advance(.3f).isEmpty())
            assertEquals(listOf(BoardSound.CHECK), advance(.2f))
            assertTrue(advance(1f).isEmpty())
        }
    }

    @Test fun castlingPlaysOnceAndEndTurnMateReplacesPendingCheck() {
        val castle = move(1, 1, 4, 6)
        snapshot(1, listOf(piece(1, 4, body = "KING"), piece(2, 7, body = "ROOK")))
        val after = listOf(piece(1, 6, body = "KING"), piece(2, 5, body = "ROOK"))
        snapshot(2, after, listOf(castle), checked = true)
        assertEquals(2, movements.active.size)
        assertTrue(advance(.2f).isEmpty())
        snapshot(3, after, listOf(castle), checked = true, outcome = "CHECKMATE", turn = 2)
        assertEquals(listOf(BoardSound.MATE), advance(.3f))
        snapshot(4, after, listOf(castle), checked = true, outcome = "CHECKMATE", turn = 2)
        assertTrue(advance(1f).isEmpty())
    }

    @Test fun checkAndMateWithoutMovesWaitForAbilityEffects() {
        val pieces = listOf(piece(1, 1))
        val ability = """{"id":4,"kind":"ABILITY_USED","turn_number":1,"actor_id":1,"ability_id":"HOOK"}"""
        snapshot(1, pieces)
        snapshot(2, pieces, listOf(ability), checked = true)
        assertTrue(advance(1f, effectsBusy = true).isEmpty())
        assertEquals(listOf(BoardSound.CHECK), advance(0f))
        snapshot(3, pieces, listOf(ability), checked = true, outcome = "CHECKMATE", turn = 2)
        assertTrue(advance(.1f, effectsBusy = true).isEmpty())
        assertEquals(listOf(BoardSound.MATE), advance(0f))
        assertTrue(advance(1f).isEmpty())
    }

    @Test fun continuedDragUsesItsLandingTimeAndRejectedDragMakesNoSound() {
        snapshot(1, listOf(piece(1, 1)))
        val from = OnlineSquare(2, 1)
        val to = OnlineSquare(2, 2)
        val pose = PiecePose(Point(30f, 20f), Point(30f, 18f), 5f, 1f)
        assertFalse(movements.continueDrag(1, from, to, pose))
        assertTrue(advance(1f).isEmpty())
        snapshot(2, listOf(piece(1, 2)), listOf(move(9, 1, 1, 2)))
        assertTrue(advance(.25f).isEmpty())
        assertTrue(movements.continueDrag(1, from, to, pose))
        assertTrue(advance(.3f).isEmpty())
        assertEquals(listOf(BoardSound.MOVE), advance(.15f))
        assertTrue(advance(1f).isEmpty())
    }

    @Test fun hiddenCancelledReconnectAndNewRoomMovesAreSilent() {
        val first = move(9, 1, 1, 2)
        snapshot(1, listOf(piece(1, 1)))
        snapshot(2, listOf(piece(1, 2)), listOf(first))
        snapshot(3, emptyList(), listOf(first))
        assertTrue(advance(1f).isEmpty())
        val hiddenOrigin = move(11, 1, 2, 4)
        snapshot(4, listOf(piece(1, 4)), listOf(hiddenOrigin))
        assertTrue(advance(1f).isEmpty())
        movements.reset()
        sounds.reset()
        snapshot(6, listOf(piece(1, 5)), listOf(move(12, 1, 4, 5)), checked = true)
        assertTrue(advance(1f).isEmpty())
        snapshot(7, listOf(piece(1, 6)), listOf(move(13, 1, 5, 6)))
        snapshot(9, listOf(piece(2, 2)), listOf(move(14, 2, 1, 2)), match = "another")
        assertTrue(advance(1f).isEmpty())
    }

    @Test fun editorChangesAndNonMateOutcomesAreSilent() {
        for (reason in listOf("RESIGNATION", "TIMEOUT", "STALEMATE")) {
            snapshot(1, listOf(piece(1, 1)), match = reason)
            snapshot(2, listOf(piece(1, 2)), checked = true, match = reason)
            assertTrue(advance(1f).isEmpty())
            snapshot(3, listOf(piece(1, 2)), checked = true, outcome = reason, match = reason)
            assertTrue(advance(1f).isEmpty())
        }
    }
}
