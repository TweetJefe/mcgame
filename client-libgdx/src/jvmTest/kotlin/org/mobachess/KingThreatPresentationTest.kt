package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.ClientGameState
import org.mobachess.match.state.ClientStateReducer
import org.mobachess.match.state.OnlineSide
import org.mobachess.presentation.KingThreatPresentation
import model.Position

class KingThreatPresentationTest {
    private fun state(checks: String = "[]", reason: String? = null, winner: String? = null, version: Long = 1,
                      viewer: String = "WHITE", includeChecks: Boolean = true) = ClientGameState.decode("check", version, JsonReader().parse("""
        {"phase":"ACTIVE","viewer_side":"$viewer","active_side":"WHITE","turn_number":1,"move_used":false,
         ${if (includeChecks) "\"checked_sides\":$checks," else ""}
         "pieces":[{"id":1,"side":"WHITE","body":"KING","position":{"row":0,"column":0}},
                   {"id":2,"side":"BLACK","body":"KING","position":{"row":7,"column":7}}],
         "clock":{"white_ns":$version,"black_ns":99},
         "outcome":{"finished":${reason != null},"reason":${reason?.let { "\"$it\"" } ?: "null"},"winner":${winner?.let { "\"$it\"" } ?: "null"}}}
        """))

    @Test fun serverCheckMapsToTheCorrectKingAndClearsWithNewSnapshot() {
        val checked = state("[\"WHITE\"]")
        val notice = KingThreatPresentation.online(checked)!!
        assertEquals("Шах белому королю", notice.text)
        assertEquals(listOf(Position(0, 0)), notice.squares)
        val black = KingThreatPresentation.online(state("[\"BLACK\"]"))!!
        assertEquals(listOf(Position(7, 7)), black.squares)
        assertNull(KingThreatPresentation.online(ClientStateReducer.apply(checked, state(version=2)).state))
    }

    @Test fun clockOnlyUpdatesKeepConfirmedCheckAndOldServerDefaultsToNoCheck() {
        val checked = state("[\"WHITE\"]")
        assertEquals(setOf(OnlineSide.WHITE), ClientStateReducer.apply(checked, state()).state.checkedSides)
        assertTrue(state(includeChecks=false).checkedSides.isEmpty())
        try { (checked.checkedSides as MutableSet).clear(); fail("Mutable check projection") }
        catch (_: UnsupportedOperationException) { }
    }

    @Test fun mateUsesConfirmedWinnerEvenWithoutCheckFieldAndStalemateIsNotMate() {
        val loss = KingThreatPresentation.online(state(reason="CHECKMATE", winner="BLACK"))!!
        assertTrue(loss.mate)
        assertEquals("Мат • Вы проиграли", loss.text)
        assertEquals(listOf(Position(0, 0)), loss.squares)
        assertEquals("Мат • Вы победили", KingThreatPresentation.online(state(reason="CHECKMATE", winner="BLACK", viewer="BLACK"))!!.text)
        assertNull(KingThreatPresentation.online(state("[\"WHITE\"]", reason="STALEMATE")))
        assertNull(KingThreatPresentation.online(state("[\"WHITE\"]", reason="RESIGNATION", winner="BLACK")))
    }
}
