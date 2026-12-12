package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.assets.OnlineSkillIconCatalog
import org.mobachess.match.state.ClientGameState
import org.mobachess.presentation.hud.OnlineHeroHudModel

class OnlineHeroHudTest {
    private fun ability(id: String, borrowed: Boolean = false, available: Boolean = true, selection: String = "SQUARE") =
        """{"id":"$id","display_name":"$id","selection":"$selection","available":$available,"borrowed":$borrowed,"code":"${if(available) "SUCCESS" else "ULTIMATE_NOT_READY"}"}"""
    private fun state(hero: String = "PUDGE", abilities: String = listOf(ability("HOOK",available=false),ability("EBISU_LUCK",selection="NONE")).joinToString(","), enemy: Boolean = false, visible: Boolean = true) =
        ClientGameState.decode("hud",1,JsonReader().parse("""
        {"phase":"ACTIVE","viewer_side":"WHITE","active_side":"WHITE","turn_number":1,"move_used":false,
         "pieces":[{"id":2,"side":"${if(enemy) "BLACK" else "WHITE"}","body":"ROOK","hero_id":"$hero","hero_name":"Hero",
          "position":{"row":3,"column":3},"cooldown":2,"ultimate_charge":1,"resources_visible":$visible,"abilities":[$abilities]}],
         "items":{"inventories":[{"piece_id":2,"slots":["WITHERED_BRANCH",null,"LOST_TELESCOPE"]}]},
         "clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}
        """))

    @Test fun sidebarUsesViewerSideAndTheSameSlotsEvenDuringOpponentsTurn() {
        fun piece(id: Int, extra: String, side: String = "BLACK") =
            """{"id":$id,"side":"$side","body":"ROOK","position":{"row":${id / 8},"column":${id % 8}}$extra}"""
        val heroes = listOf(7, 2, 5, 6, 8, 1).map { id ->
            piece(id, ""","hero_id":"PUDGE","cooldown":$id,"ultimate_charge":2,
                "abilities":[${ability("HOOK", available = false)}]""")
        }
        val others = listOf(
            piece(3, ""),
            piece(4, ""","hero_id":"ARES"""", "WHITE"),
            piece(9, ""","hero_id":"PUDGE","is_illusion":true"""),
            piece(10, ""","hero_id":"PUDGE""""),
            piece(11, ""","hero_id":"NONE"""")
        )
        val snapshot = ClientGameState.decode("sidebar", 3, JsonReader().parse("""
            {"phase":"ACTIVE","viewer_side":"BLACK","active_side":"WHITE","turn_number":3,"move_used":false,
             "pieces":[${(heroes + others).joinToString(",")}],
             "final":{"illusions":[{"piece_id":10,"source_id":1,"born_at":{"row":1,"column":2},
                "born_turn":2,"expires_after_turn":5,"extended":false}]},
             "clock":{"white_ns":100,"black_ns":100},"outcome":{"finished":false}}
        """))
        val rows = OnlineHeroHudModel.sidebarHeroes(snapshot)
        assertEquals(listOf(1, 2, 5, 6, 7, 8), rows.map { it.piece?.id })
        rows.forEach { assertEquals(OnlineHeroHudModel.from(snapshot, it.piece?.id), it) }
    }

    @Test fun sidebarCanBeEmptyAndKeepsHiddenResourcesPrivate() {
        assertTrue(OnlineHeroHudModel.sidebarHeroes(null).isEmpty())
        assertTrue(OnlineHeroHudModel.sidebarHeroes(state(enemy = true)).isEmpty())
        val hidden = OnlineHeroHudModel.sidebarHeroes(state(visible = false)).single()
        assertNull(hidden.cooldown)
        assertNull(hidden.ultimateCharge)
    }

    @Test fun onlySandboxShowsTheOtherColorIfTheActiveSideHasNoHeroes() {
        val other = state(enemy = true, visible = false)
        assertTrue(OnlineHeroHudModel.sidebarHeroes(other).isEmpty())
        val row = OnlineHeroHudModel.sidebarHeroes(other, sandbox = true).single()
        assertEquals(OnlineHeroHudModel.from(other, 2), row)
        assertFalse(row.own)
        assertNull(row.cooldown)
        assertNull(row.ultimateCharge)
    }

    @Test fun ownHudUsesServerResourcesAndEbisuLuckMetadata() {
        val hud = OnlineHeroHudModel.from(state(),2)
        assertTrue(hud.own);assertEquals(2,hud.cooldown);assertEquals(1,hud.ultimateCharge)
        assertEquals(listOf("HOOK","EBISU_LUCK"),hud.skills.map { it.ability!!.id })
        assertEquals("Испытать удачу",hud.skills[1].title)
        assertTrue(hud.skills[1].ability!!.available)
        assertFalse(hud.skills[0].ability!!.available)
        assertEquals("NONE",hud.skills[1].ability!!.selection)
        assertTrue(hud.skills[1].iconPath!!.endsWith("ebisu_ult.png"))
        assertEquals(listOf("WITHERED_BRANCH",null,"LOST_TELESCOPE"),hud.inventory)
    }
    @Test fun enemyResourcesStayHiddenEvenIfMalformedSnapshotContainsThem() {
        val own = OnlineHeroHudModel.from(state(),2);assertNotNull(own.cooldown)
        val enemy = OnlineHeroHudModel.from(state(enemy=true),2)
        assertFalse(enemy.own);assertNull(enemy.cooldown);assertNull(enemy.ultimateCharge)
        assertEquals(own.inventory,enemy.inventory)
        val privateHidden = OnlineHeroHudModel.from(state(visible=false),2)
        assertNull(privateHidden.cooldown);assertNull(privateHidden.ultimateCharge)
        assertNull(OnlineHeroHudModel.from(state(),999).piece)
        assertTrue(OnlineHeroHudModel.from(null,2).skills.isEmpty())
    }
    @Test fun passiveSkillsKeepTheirArtSlotsWithoutInventingActions() {
        val ares = OnlineHeroHudModel.from(state("ARES",ability("SPEAR")),2)
        assertEquals(2,ares.skills.size);assertFalse(ares.skills[0].passive)
        assertTrue(ares.skills[1].passive);assertNull(ares.skills[1].ability)
        val izba = OnlineHeroHudModel.from(state("IZBA",ability("SUMMON_YAGA")),2)
        assertTrue(izba.skills[0].passive);assertEquals("SUMMON_YAGA",izba.skills[1].ability!!.id)
    }
    @Test fun ginsengKeepsBothNativeActionsAndSeparateBorrowedIcon() {
        val abilities = listOf(ability("DISPLACE",selection="TARGET_AND_DESTINATION"),ability("COPY_SPELL"),ability("HOOK",borrowed=true)).joinToString(",")
        val hud = OnlineHeroHudModel.from(state("GINSENG",abilities),2)
        assertEquals(listOf("DISPLACE","COPY_SPELL","HOOK"),hud.skills.map { it.ability!!.id })
        assertTrue(hud.skills[2].ability!!.borrowed)
        assertTrue(hud.skills[2].title.startsWith("Копия:"))
        assertTrue(hud.skills[2].iconPath!!.endsWith("ebisu_skill.png"))
        assertEquals("TARGET_AND_DESTINATION",hud.skills[0].ability!!.selection)
    }
    @Test fun namespacedAndUnknownServerAbilitiesRemainUsable() {
        listOf("leshy.vine","phoenix.rebirth","supernova.pull","strix.timeSkip","shiva.rebirth","sunwukong.clone","EBISU_LUCK").forEach {
            assertNotNull("Missing icon for $it",OnlineSkillIconCatalog.forAbility(it)?.iconPath)
        }
        val hud=OnlineHeroHudModel.from(state("UNKNOWN",ability("FUTURE_SKILL")),2)
        assertEquals("FUTURE_SKILL",hud.skills.single().ability!!.id)
        assertNull(hud.skills.single().iconPath)
        val legacy=OnlineHeroHudModel.from(state(abilities=ability("HOOK")+","+ability("SWALLOW")),2)
        assertEquals("SWALLOW",legacy.skills[1].ability!!.id)
    }
}
