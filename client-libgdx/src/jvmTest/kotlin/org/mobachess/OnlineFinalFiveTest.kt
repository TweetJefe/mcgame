package org.mobachess

import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.*
import org.mobachess.presentation.animation.*
import org.mobachess.screen.OnlineMatchInput
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.GameProtocol

class OnlineFinalFiveTest {
    private fun state(version: Long, final: String = "{}", pieces: String = "", events: String = "", turn: Int = 3, active: String = "WHITE") =
        ClientGameState.decode("final", version, JsonReader().parse("""
        {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"$active","turn_number":$turn,"move_used":true,
        "pieces":[$pieces],"events":[$events],"final":$final,"clock":{"white_ns":$version,"black_ns":99},"outcome":{"finished":false}}
        """))
    private val piece = """{"id":3,"side":"WHITE","body":"BISHOP","hero_id":"GINSENG","move_available":true,"position":{"row":2,"column":2},"abilities":[
        {"id":"DISPLACE","display_name":"Native","selection":"TARGET_AND_DESTINATION","available":true,"borrowed":false},
        {"id":"DISPLACE","display_name":"Copy","selection":"TARGET_AND_DESTINATION","available":true,"borrowed":true}]}"""
    @Test fun ownAndBorrowedSameIdRemainDistinctAndClownMoveHintSurvivesUsedBudget() {
        val snapshot = state(2, pieces = piece)
        assertEquals(listOf(false, true), snapshot.pieces.single().abilities.map { it.borrowed })
        assertTrue(snapshot.moveUsed); assertTrue(snapshot.pieces.single().moveAvailable)
        assertTrue(ClientStateReducer.apply(snapshot, state(2)).state.pieces.single().moveAvailable)
    }
    @Test fun allFinalStateCollectionsDecodeAndStayImmutableAcrossClockUpdates() {
        val encoded = """{"borrowed_slots":[{"piece_id":3,"ability_id":"DISPLACE","source_id":4,"copied_turn":1,"ready":true}],
        "boxes":[{"piece_id":5,"expires_after_turn":7}],
        "illusions":[{"piece_id":6,"source_id":3,"born_at":{"row":2,"column":2},"born_turn":2,"expires_after_turn":7,"extended":true}],
        "temporary_forms":[{"piece_id":3,"original_body":"BISHOP","chosen_body":"KNIGHT","expires_after_turn":5}],
        "lotuses":[{"piece_id":9,"source_id":3,"cast_turn":2,"expires_after_turn":8,"radius":2,"square":{"row":4,"column":5},"cells":[{"row":4,"column":6}]}],
        "births":[{"piece_id":10,"caster_id":3,"corpse_id":8,"born_turn":2,"hero_id":"NONE","body":"PAWN","square":{"row":1,"column":2}}],
        "pending_skip":{"source_id":null,"turn":4,"side":"BLACK"}}"""
        val before = state(2, encoded)
        assertEquals("KNIGHT", before.final.temporaryForms.single().chosenBody)
        assertEquals(OnlineSquare(4,6), before.final.lotuses.single().cells.single())
        assertEquals(8, before.final.births.single().corpseId)
        assertNull(before.final.pendingSkip!!.sourceId)
        assertEquals(before.final, ClientStateReducer.apply(before, state(2)).state.final)
        try { (before.final.lotuses.single().cells as MutableList).clear(); fail("Mutable lotus footprint") } catch (_: UnsupportedOperationException) {}
        try { (before.final.births as MutableList).clear(); fail("Mutable births") } catch (_: UnsupportedOperationException) {}
    }
    @Test fun summonedWardBirthHasNoCorpseOrHeroIdentity() {
        val snapshot = state(2, final = """{"births":[{"piece_id":13,"caster_id":5,"corpse_id":null,"born_turn":11,"hero_id":null,"body":"WARD","square":{"row":4,"column":5}}]}""")
        val birth = snapshot.final.births.single()
        assertNull(birth.corpseId); assertNull(birth.heroId); assertEquals("WARD",birth.body)
    }
    @Test fun finalAbilitiesAndEffectsPlayOnceEvenWhenSourceIsHidden() {
        val ids = OnlineFinalEvents.abilities + OnlineFinalEvents.effects
        val events = ids.mapIndexed { i, id -> """{"id":${i+1},"kind":"${if (id in OnlineFinalEvents.abilities) "ABILITY_USED" else "MECHANIC_EFFECT"}","turn_number":3,
          "ability_id":${if (id in OnlineFinalEvents.abilities) "\"$id\"" else "null"},"effect_type":"$id","borrowed":true,"copied_ability_id":"BOX",
          "from_position":{"row":2,"column":2},"to_position":{"row":4,"column":3},"effect_attributes":{}}""" }.joinToString(",")
        val timeline = OnlineAbilityTimeline(); val before = state(1); timeline.accept(null,before)
        val after = state(2, events=events, turn=5)
        timeline.accept(before,after)
        assertEquals(ids.size,timeline.startedCount)
        assertTrue(timeline.terrainActive.all { it.actor == null && it.event.borrowed && it.event.copiedAbilityId == "BOX" })
        timeline.accept(after, after); assertEquals(ids.size,timeline.startedCount)
        timeline.reset(); timeline.accept(after, state(3,events=events)); assertFalse(timeline.busy)
        assertEquals(ids.size,timeline.startedCount)
    }
    private fun receive(session: OnlineGameSession, text: String) {
        val method = OnlineGameSession::class.java.getDeclaredMethod("receive", org.mobachess.transport.game.GameServerMessage::class.java)
        method.isAccessible = true; method.invoke(session, GameProtocol.decode(text))
    }
    private fun field(session: OnlineGameSession, name: String): Any? = OnlineGameSession::class.java.getDeclaredField(name).let { it.isAccessible=true; it.get(session) }
    private fun session(pieces: String = piece): OnlineGameSession {
        val session = OnlineGameSession("wss://unused", "unused", { it() })
        receive(session, """{"protocol_version":1,"type":"Snapshot","match_id":"final","state_version":2,"payload":
          {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":3,"move_used":true,"pieces":[$pieces],"clock":{"white_ns":99,"black_ns":99},"outcome":{"finished":false}}}""")
        OnlineGameSession::class.java.getDeclaredField("connected").let { it.isAccessible=true; it.set(session,true) }
        session.select(3); return session
    }
    private fun targets(session: OnlineGameSession, borrowed: Boolean, target: String = "null", destinations: String = "[]", version: Int = 2) {
        receive(session, """{"protocol_version":1,"type":"AbilityTargets","request_id":"${field(session,"targetRequest")}","match_id":"final","state_version":$version,
        "payload":{"piece_id":3,"ability_id":"DISPLACE","borrowed":$borrowed,"target":$target,"targets":[{"row":3,"column":3}],"destinations":$destinations}}""")
    }
    @Test fun twoStageSelectionRejectsWrongChannelAndStaleOrWrongTargetReplies() {
        session().use { session ->
            session.selectAbility("DISPLACE", true)
            targets(session,false); assertTrue(session.targets.isEmpty())
            targets(session,true,version=1); assertTrue(session.targets.isEmpty())
            targets(session,true); assertEquals(listOf(OnlineSquare(3,3)),session.targets)
            session.chooseAbilitySquare(OnlineSquare(3,3)); assertEquals(OnlineSquare(3,3),session.selectedTarget); assertTrue(session.targets.isEmpty())
            targets(session,true); assertTrue(session.targets.isEmpty())
            targets(session,true,target="""{"row":3,"column":3}""",destinations="""[{"row":4,"column":3}]""")
            session.cast(OnlineSquare(3,3),OnlineSquare(7,7)); assertEquals("DISPLACE",session.selectedAbility)
            session.chooseAbilitySquare(OnlineSquare(4,3)); assertNull(session.selectedAbility); assertNull(session.selectedTarget); assertFalse(session.selectedBorrowed)
        }
    }
    @Test fun sameIdChannelSwitchClearsTargetAndReconnectClearsEntireSelection() {
        session().use { session ->
            session.selectAbility("DISPLACE",true); targets(session,true); session.chooseAbilitySquare(OnlineSquare(3,3))
            session.selectAbility("DISPLACE",false); assertFalse(session.selectedBorrowed); assertNull(session.selectedTarget); assertTrue(session.targets.isEmpty())
            session.clearSelection(); assertNull(session.selectedPiece)
        }
    }
    @Test fun rightClickCancelsPieceAndAbilitySelectionBeforeBoardOrHudHandleIt() {
        val otherPiece = """{"id":4,"side":"WHITE","body":"PAWN","position":{"row":1,"column":1}}"""
        session("$piece,$otherPiece").use { session ->
            val clicks = mutableListOf<Int>()
            val input = OnlineMatchInput(session, object : InputAdapter() {
                override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                    clicks.add(button)
                    session.select(4)
                    return true
                }
            })

            assertEquals(3, session.selectedPiece)
            assertTrue(input.touchDown(0, 0, 0, Input.Buttons.RIGHT))
            assertNull(session.selectedPiece)

            session.select(3)
            session.selectAbility("DISPLACE", true)
            targets(session, true)
            session.chooseAbilitySquare(OnlineSquare(3, 3))
            val target = """{"row":3,"column":3}"""
            val destinations = """[{"row":4,"column":3}]"""
            targets(session, true, target, destinations)
            assertEquals(listOf(OnlineSquare(4, 3)), session.targets)
            assertTrue(input.touchDown(3, 4, 0, Input.Buttons.RIGHT))
            assertNull(session.selectedPiece)
            assertNull(session.selectedAbility)
            assertNull(session.selectedTarget)
            assertFalse(session.selectedBorrowed)
            assertTrue(session.targets.isEmpty())
            assertTrue(clicks.isEmpty())

            assertTrue(input.touchDown(1, 1, 0, Input.Buttons.LEFT))
            assertEquals(listOf(Input.Buttons.LEFT), clicks)
            assertEquals(4, session.selectedPiece)
        }
    }

    @Test fun timeSkipUsesAuthoritativeTurnAndClockWithoutClientTurnSynthesis() {
        val before=state(2,turn=13); val after=state(3,turn=15,active="WHITE")
        val result=ClientStateReducer.apply(before,after).state
        assertEquals(15,result.turnNumber); assertEquals(OnlineSide.WHITE,result.activeSide); assertEquals(3L,result.clock.whiteNs)
    }
}
