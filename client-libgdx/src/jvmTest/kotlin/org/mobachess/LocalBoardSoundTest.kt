package org.mobachess

import model.Position
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.audio.BoardSound
import org.mobachess.audio.LocalBoardSoundTimeline
import org.mobachess.session.LocalGameSession

class LocalBoardSoundTest {
    @Test fun moveWaitsForDraggedFigureAndRejectedMoveIsSilent() {
        val session = LocalGameSession.preview()
        val sounds = LocalBoardSoundTimeline()
        fun tick(floating: Boolean) = sounds.update(session, session.snapshot(), null) { floating }
        assertNull(tick(false))
        session.move(Position(1, 4), Position(4, 4))
        assertNull(tick(false))
        assertTrue(session.move(Position(1, 4), Position(3, 4)).isSuccess)
        assertNull(tick(true))
        assertNull(tick(true))
        assertEquals(BoardSound.MOVE, tick(false))
        assertNull(tick(false))
    }

    @Test fun openingExistingSessionDoesNotPlayHistoryAndClickMovePlaysImmediately() {
        val session = LocalGameSession.preview()
        val sounds = LocalBoardSoundTimeline()
        sounds.update(session, session.snapshot(), null) { false }
        assertTrue(session.move(Position(1, 4), Position(3, 4)).isSuccess)
        assertEquals(BoardSound.MOVE, sounds.update(session, session.snapshot(), null) { false })
        val reopened = LocalBoardSoundTimeline()
        assertNull(reopened.update(session, session.snapshot(), null) { false })
    }
}
