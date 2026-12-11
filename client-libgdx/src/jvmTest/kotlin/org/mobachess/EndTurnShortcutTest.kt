package org.mobachess

import com.badlogic.gdx.Input
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.screen.EndTurnShortcut

class EndTurnShortcutTest {
    @Test fun holdingEnterSubmitsOnceUntilRelease() {
        var turns = 0
        val input = EndTurnShortcut({ false }) { turns++ }
        assertTrue(input.keyDown(Input.Keys.ENTER))
        repeat(5) { assertTrue(input.keyDown(Input.Keys.ENTER)) }
        assertEquals(1, turns)
        assertTrue(input.keyUp(Input.Keys.ENTER))
        input.keyDown(Input.Keys.ENTER)
        assertEquals(2, turns)
    }

    @Test fun modalOrTextInputReceivesEnterWithoutFinishingTurn() {
        var blocked = true
        var turns = 0
        val input = EndTurnShortcut({ blocked }) { turns++ }
        assertFalse(input.keyDown(Input.Keys.ENTER))
        blocked = false
        input.keyDown(Input.Keys.ENTER)
        assertEquals(0, turns)
        input.keyUp(Input.Keys.ENTER)
        input.keyDown(Input.Keys.ENTER)
        assertEquals(1, turns)
    }

    @Test fun keypadEnterWorksAndOverlappingEnterKeysDoNotDoubleSubmit() {
        var turns = 0
        val input = EndTurnShortcut({ false }) { turns++ }
        input.keyDown(Input.Keys.NUMPAD_ENTER)
        input.keyDown(Input.Keys.ENTER)
        assertEquals(1, turns)
        input.keyUp(Input.Keys.NUMPAD_ENTER)
        input.keyDown(Input.Keys.ENTER)
        assertEquals(1, turns)
        input.keyUp(Input.Keys.ENTER)
        input.keyDown(Input.Keys.NUMPAD_ENTER)
        assertEquals(2, turns)
    }

    @Test fun unrelatedKeysRemainAvailable() {
        val input = EndTurnShortcut({ false }) { fail("Unexpected end turn") }
        assertFalse(input.keyDown(Input.Keys.Q))
        assertFalse(input.keyUp(Input.Keys.Q))
    }
}
