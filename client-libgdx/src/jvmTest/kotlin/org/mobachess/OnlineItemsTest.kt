package org.mobachess

import com.badlogic.gdx.utils.JsonReader
import org.junit.Assert.*
import org.junit.Test
import org.mobachess.match.state.*
import org.mobachess.session.online.OnlineGameSession
import org.mobachess.transport.game.*
import java.util.UUID

class OnlineItemsTest {
    private val catalog = """[{"item_id":"WITHERED_BRANCH","name":"Withered Branch","price":1,"targeted":true},{"item_id":"GINSENGS_ROOT","name":"Ginseng's Root","price":7,"targeted":false}]"""
    private fun items(slots: String = "[null,null,null]", stock: Int = 3) = """{"catalog":$catalog,"inventories":[{"piece_id":3,"slots":$slots}],"branch_stock":$stock}"""
    private fun payload(shop: String? = items(), active: String = "WHITE", gold: Int = 20, finished: Boolean = false) = """
        {"phase":"${if (finished) "FINISHED" else "ACTIVE"}","viewer_side":"WHITE","active_side":"$active","turn_number":1,"move_used":false,
        "pieces":[{"id":3,"side":"WHITE","body":"ROOK","hero_id":"PUDGE","position":{"row":0,"column":0}},{"id":9,"side":"BLACK","body":"ROOK","hero_id":"PUDGE","position":{"row":7,"column":0}}],
        "economy":{"white_halves":$gold,"black_halves":12},${shop?.let { "\"items\":$it," }.orEmpty()}
        "clock":{"white_ns":99,"black_ns":99},"outcome":{"finished":$finished}}
    """
    private fun state(version: Long, shop: String? = items()) = ClientGameState.decode("match", version, JsonReader().parse(payload(shop)))

    @Test fun pocketWarriorsAreIdentifiableOnBothSidesAndOldPawnsStayOrdinary() {
        val pawns = payload().replace("\"body\":\"ROOK\",\"hero_id\":\"PUDGE\"", "\"body\":\"PAWN\"")
        fun decode(json: String) = ClientGameState.decode("match", 1, JsonReader().parse(json)).pieces
        assertTrue(decode(pawns).none { it.pocketWarrior })
        val marked = pawns.replace("\"body\":\"PAWN\"", "\"body\":\"PAWN\",\"pocket_warrior\":true")
        val warriors = decode(marked)
        assertEquals(setOf(OnlineSide.WHITE, OnlineSide.BLACK), warriors.map { it.side }.toSet())
        assertTrue(warriors.all { it.pocketWarrior && it.body == "PAWN" && it.heroId == null })
    }

    @Test fun onlyHeroesAndKingCanOpenShopOrSendPurchases() {
        Harness().use { h ->
            val ordinary = payload(items()).replace(",\"hero_id\":\"PUDGE\"", "")
            val sent = h.wire.sent.size
            h.wire.emit("Snapshot", ordinary, 2)
            assertFalse(h.session.canOpenShop(3))
            assertFalse(h.session.buyItem(3, "WITHERED_BRANCH"))
            assertEquals(sent, h.wire.sent.size)
            h.wire.emit("Snapshot", ordinary.replace("\"body\":\"ROOK\"", "\"body\":\"KING\""), 3)
            assertTrue(h.session.canOpenShop(3))
            assertTrue(h.session.canBuyItem(3, "WITHERED_BRANCH"))
            h.wire.emit("Snapshot", payload(items()), 4)
            assertTrue(h.session.canOpenShop(3))
            assertTrue(h.session.buyItem(3, "WITHERED_BRANCH"))
        }
    }

    @Test fun ordinaryPieceAndIllusionStayIneligibleEvenWithMoneyAndFreeSlots() {
        Harness().use { h ->
            for ((index, body) in listOf("PAWN", "KNIGHT", "BISHOP", "ROOK", "QUEEN").withIndex()) {
                val ordinary = payload(items()).replace(",\"hero_id\":\"PUDGE\"", "")
                    .replace("\"body\":\"ROOK\"", "\"body\":\"$body\"")
                h.wire.emit("Snapshot", ordinary, index + 2L)
                assertFalse(h.session.canOpenShop(3))
                assertFalse(h.session.canBuyItem(3, "WITHERED_BRANCH"))
            }
            h.wire.emit("Snapshot", payload(items()).replace("PUDGE", "ILLUSION"), 8)
            assertFalse(h.session.canOpenShop(3))
        }
    }

    @Test fun oldMatchShopPolicyAllowsOrdinaryBuyerAndExistingItemsRemainUsable() {
        Harness().use { h ->
            val inventory = items("[\"WITHERED_BRANCH\",null,null]")
            val ordinary = payload(inventory).replace(",\"hero_id\":\"PUDGE\"", "")
            h.wire.emit("Snapshot", ordinary, 2)
            assertFalse(h.session.canOpenShop(3))
            assertTrue(h.session.canUseItem(3, 0))
            val legacy = ordinary.replace("\"items\":{", "\"items\":{\"hero_shop_only\":false,")
            h.wire.emit("Snapshot", legacy, 3)
            assertTrue(h.session.canOpenShop(3))
            assertTrue(h.session.canBuyItem(3, "WITHERED_BRANCH"))
        }
    }

    @Test fun catalogNullableSlotsAndStockDecodeWithoutInventingEnemyInventory() {
        val state = state(1, items("[null,\"GINSENGS_ROOT\",null]", 2))
        assertEquals("Ginseng's Root", state.items.catalog[1].name)
        assertEquals(7, state.items.catalog[1].price); assertFalse(state.items.catalog[1].targeted)
        assertEquals(listOf(null, "GINSENGS_ROOT", null), state.items.inventory(3)!!.slots)
        assertEquals(2, state.items.branchStock); assertNull(state.items.inventory(9))
        try { (state.items.inventory(3)!!.slots as MutableList).clear(); fail("Mutable slots") } catch (_: UnsupportedOperationException) {}
        try { (state.items.catalog as MutableList).clear(); fail("Mutable catalog") } catch (_: UnsupportedOperationException) {}
        try { (state.items.inventories as MutableList).clear(); fail("Mutable inventories") } catch (_: UnsupportedOperationException) {}
    }
    @Test fun oldSnapshotsAndClockOnlyRevisionsPreserveConfirmedShop() {
        assertTrue(state(1, null).items.catalog.isEmpty()); assertEquals(0, state(1, null).items.branchStock)
        val current = state(2, items("[\"WITHERED_BRANCH\",null,null]"))
        assertSame(current.items, ClientStateReducer.apply(current, state(2)).state.items)
        assertSame(current, ClientStateReducer.apply(current, state(1)).state)
        assertEquals(listOf(null,null,null), ClientStateReducer.apply(current, state(3)).state.items.inventory(3)!!.slots)
    }
    @Test(expected = IllegalArgumentException::class) fun invalidSlotCountCannotBecomeConfirmedInventory() {
        state(1, items("[null,null]"))
    }

    @Test fun pocketWarriorStockBlocksPurchasesUntilConfirmedSnapshotHasStock() {
        fun shop(stock: Int) = items().replace("\"catalog\":$catalog",
            "\"catalog\":[{\"item_id\":\"POCKET_WARRIOR\",\"name\":\"Pocket Warrior\",\"price\":3,\"targeted\":true}]")
            .dropLast(1) + ",\"pocket_warrior_stock\":$stock}"
        Harness().use { h ->
            h.wire.emit("Snapshot", payload(shop(0)), 2)
            assertEquals(0, h.session.state!!.items.pocketWarriorStock)
            assertFalse(h.session.canBuyItem(3, "POCKET_WARRIOR"))
            val sent = h.wire.sent.size
            assertFalse(h.session.buyItem(3, "POCKET_WARRIOR"))
            assertEquals(sent, h.wire.sent.size)
            h.wire.emit("Snapshot", payload(shop(1)), 3)
            assertEquals(1, h.session.state!!.items.pocketWarriorStock)
            assertTrue(h.session.canBuyItem(3, "POCKET_WARRIOR"))
        }
        assertEquals(3, state(1).items.pocketWarriorStock)
    }

    @Test fun piratesSightStockBlocksPurchasesAndDecodesForTheCurrentViewer() {
        fun shop(stock: Int) = items().replace("\"catalog\":$catalog",
            "\"catalog\":[{\"item_id\":\"PIRATES_SIGHT\",\"name\":\"Pirate's Sight\",\"price\":2,\"targeted\":true}]")
            .dropLast(1) + ",\"pirates_sight_stock\":$stock}"
        Harness().use { h ->
            h.wire.emit("Snapshot", payload(shop(0)), 2)
            assertEquals(0, h.session.state!!.items.piratesSightStock)
            assertFalse(h.session.canBuyItem(3, "PIRATES_SIGHT"))
            val sent = h.wire.sent.size
            assertFalse(h.session.buyItem(3, "PIRATES_SIGHT"))
            assertEquals(sent, h.wire.sent.size)
            h.wire.emit("Snapshot", payload(shop(1)), 3)
            assertEquals(1, h.session.state!!.items.piratesSightStock)
            assertTrue(h.session.canBuyItem(3, "PIRATES_SIGHT"))
        }
        assertEquals(3, state(1).items.piratesSightStock)
    }

    private class Wire(val incoming: (GameServerMessage) -> Unit, val failed: (String) -> Unit) : OnlineGameTransport {
        val sent = mutableListOf<String>()
        override fun connect(url: String, onOpen: () -> Unit) = onOpen()
        override fun send(message: String) { sent.add(message) }
        override fun close() {}
        override fun close(finalMessage: String?) {}
        fun emit(type: String, payload: String, version: Long? = null, request: String? = null, match: String? = "match") {
            incoming(GameProtocol.decode("""{"protocol_version":1,"type":"$type","payload":$payload,"match_id":${match?.let { "\"$it\"" } ?: "null"},"state_version":${version ?: "null"},"request_id":${request?.let { "\"$it\"" } ?: "null"}}"""))
        }
    }
    private inner class Harness(sandbox: Boolean = false, initial: String = payload()) : AutoCloseable {
        val wires = mutableListOf<Wire>()
        val session = OnlineGameSession("wss://unused", "ticket", { it() }, createTransport = { message, error -> Wire(message, error).also(wires::add) }, sandbox = sandbox)
        val wire get() = wires.last()
        init {
            session.connect(); wire.emit("Authenticated", "{}", match = null)
            wire.emit("MatchFound", """{"phase":"MATCH"}""")
            wire.emit("Snapshot", initial, 1)
        }
        fun buy(): String {
            assertNull(session.selectedPiece)
            assertTrue(session.buyItem(3, "WITHERED_BRANCH"))
            return JsonReader().parse(wire.sent.last()).getString("request_id")
        }
        override fun close() = session.close()
    }
    @Test fun catchSelectionIsVersionedAndWaitsForTheAuthoritativeInventory() {
        Harness().use { h ->
            val offers = """{"piece_id":3,"items":["WITHERED_BRANCH","GINSENGS_ROOT","PIRATES_SIGHT"],"can_take":true,"sale_gold":2}"""
            val third = """{"item_id":"PIRATES_SIGHT","name":"Sight","price":3,"targeted":true}"""
            val shop = items().replace(catalog, catalog.dropLast(1) + ",$third]").dropLast(1) + ""","offer":$offers}"""
            h.wire.emit("Snapshot", payload(shop), 2)
            val snapshot = h.session.state!!
            assertFalse(h.session.canOpenShop(3))
            assertFalse(h.session.resolveItemOffer("POCKET_WARRIOR"))
            h.session.clearSelection()
            assertTrue(h.session.resolveItemOffer("GINSENGS_ROOT"))
            val command = JsonReader().parse(h.wire.sent.last())
            assertEquals("ResolveItemOffer", command.getString("type"))
            assertEquals(2L, command.getLong("expected_version"))
            assertEquals("GINSENGS_ROOT", command.get("payload").getString("choice"))
            assertEquals(3, command.get("payload").getInt("piece_id"))
            assertFalse(h.session.resolveItemOffer("SELL"))
            assertSame(snapshot, h.session.state)
            h.wire.emit("CommandResult", """{"accepted":false,"code":"STALE_VERSION"}""", 2, command.getString("request_id"))
            assertTrue(h.session.resolveItemOffer("SELL"))
            h.wire.emit("Snapshot", payload(items(), gold = 24), 3)
            assertFalse(h.session.resolveItemOffer("SELL"))
            assertEquals(3, h.session.selectedPiece)
            assertTrue(h.session.canOpenShop(3))
            assertEquals(1, h.session.goldIncome.active.size)
        }
    }

    @Test fun buyUsesRealEnvelopeAndWaitsForAuthoritativeSnapshot() {
        Harness().use { h ->
            val before = h.session.state!!
            val request = h.buy(); UUID.fromString(request)
            val encoded = JsonReader().parse(h.wire.sent.last())
            assertEquals("BuyItem", encoded.getString("type")); assertEquals("match", encoded.getString("match_id")); assertEquals(1L, encoded.getLong("expected_version"))
            assertEquals(3, encoded.get("payload").getInt("piece_id")); assertEquals("WITHERED_BRANCH", encoded.get("payload").getString("item_id"))
            assertTrue(h.session.buyPending); assertFalse(h.session.buyItem(3, "WITHERED_BRANCH")); assertSame(before, h.session.state)
            h.wire.emit("CommandResult", """{"accepted":true,"code":"SUCCESS","applied_version":2}""", 2, request)
            assertTrue(h.session.buyPending); assertSame(before, h.session.state)
            h.wire.emit("Snapshot", payload(), 1); assertTrue(h.session.buyPending)
            h.wire.emit("Snapshot", payload(items("[\"WITHERED_BRANCH\",null,null]", 2), gold = 18), 2)
            assertFalse(h.session.buyPending); assertNull(h.session.purchaseError)
            assertEquals("WITHERED_BRANCH", h.session.state!!.items.inventory(3)!!.slots[0])
            assertEquals(18, h.session.state!!.economy.whiteHalves)
            assertTrue(h.session.canBuyItem(3, "WITHERED_BRANCH"))
        }
    }
    @Test fun rejectedPurchaseFeedbackSurvivesSnapshotAndClearsOnNextBuyOrClose() {
        Harness().use { h ->
            val request = h.buy()
            h.wire.emit("CommandResult", """{"accepted":false,"code":"OUT_OF_STOCK"}""", 1, request)
            assertFalse(h.session.buyPending); assertEquals("OUT_OF_STOCK", h.session.purchaseError)
            h.wire.emit("Snapshot", payload(), 1); assertEquals("OUT_OF_STOCK", h.session.purchaseError)
            h.buy(); assertNull(h.session.purchaseError)
            h.session.close(); assertFalse(h.session.buyPending); assertNull(h.session.purchaseError)
        }
    }
    @Test fun snapshotCanPrecedeReceiptAndUnrelatedReceiptsCannotClearPending() {
        Harness().use { h ->
            val request = h.buy()
            h.wire.emit("Snapshot", payload(items("[\"WITHERED_BRANCH\",null,null]")), 2)
            assertTrue(h.session.buyPending)
            h.wire.emit("CommandResult", """{"accepted":false,"code":"UNRELATED"}""", 2, UUID.randomUUID().toString())
            assertTrue(h.session.buyPending); assertNull(h.session.purchaseError)
            h.wire.emit("CommandResult", """{"accepted":true,"code":"SUCCESS","applied_version":2}""", 2, request)
            assertFalse(h.session.buyPending)
        }
    }
    @Test fun serverPurchaseLimitBlocksEveryOfferAndNextTurnReopensShop() {
        Harness().use { h ->
            val used = items().dropLast(1) + ",\"purchase_used\":true,\"item_use_used\":true}"
            h.wire.emit("Snapshot", payload(used), 2)
            assertTrue(h.session.state!!.items.purchaseUsed)
            assertTrue(h.session.state!!.items.itemUseUsed)
            val sent = h.wire.sent.size
            assertFalse(h.session.canBuyItem(3, "WITHERED_BRANCH"))
            assertFalse(h.session.buyItem(3, "GINSENGS_ROOT"))
            assertEquals(sent, h.wire.sent.size)
            h.wire.emit("Snapshot", payload().replace("\"turn_number\":1", "\"turn_number\":3"), 3)
            assertTrue(h.session.canBuyItem(3, "WITHERED_BRANCH"))
        }
    }

    @Test fun enemySelectionInspectsPublicInventoryWithoutSendingCommandsOrKeepingOwnTargets() {
        Harness().use { h ->
            val publicShop = items().replace("\"inventories\":[",
                "\"inventories\":[{\"piece_id\":9,\"slots\":[\"GINSENGS_ROOT\",null,null]},")
            h.wire.emit("Snapshot", payload(publicShop), 2)
            h.session.select(3)
            val oldQuery = JsonReader().parse(h.wire.sent.last()).getString("request_id")
            val sent = h.wire.sent.size
            h.session.select(9)
            assertEquals(9, h.session.selectedPiece)
            assertEquals("GINSENGS_ROOT", h.session.state!!.items.inventory(9)!!.slots[0])
            assertTrue(h.session.targets.isEmpty())
            h.wire.emit("Targets", """{"piece_id":3,"targets":[{"row":1,"column":0}]}""", 2, oldQuery)
            assertTrue(h.session.targets.isEmpty())
            h.session.move(org.mobachess.match.state.OnlineSquare(1, 0))
            h.session.selectAbility("HOOK")
            h.session.cast()
            assertFalse(h.session.buyItem(9, "WITHERED_BRANCH"))
            assertEquals(sent, h.wire.sent.size)
            h.session.select(3)
            assertEquals(sent + 1, h.wire.sent.size)
            assertEquals("GetTargets", JsonReader().parse(h.wire.sent.last()).getString("type"))
            h.session.clearSelection()
            assertNull(h.session.selectedPiece)
        }
    }

    @Test fun blackViewerUsesOwnWalletAndOwnInventoryWithoutExposingOtherPieces() {
        Harness().use { h ->
            val blackShop = items().replace("\"piece_id\":3", "\"piece_id\":9")
            val blackView = payload(blackShop, active = "BLACK", gold = 100).replace("\"viewer_side\":\"WHITE\"", "\"viewer_side\":\"BLACK\"")
            h.wire.emit("Snapshot", blackView, 2)
            assertTrue(h.session.canBuyItem(9, "WITHERED_BRANCH"))
            assertFalse(h.session.canBuyItem(9, "GINSENGS_ROOT"))
            assertFalse(h.session.canBuyItem(3, "WITHERED_BRANCH"))
            assertNull(h.session.state!!.items.inventory(3))
            assertTrue(h.session.buyItem(9, "WITHERED_BRANCH"))
        }
    }
    @Test fun unavailablePurchasesDoNotSendAndReconnectReleasesPending() {
        Harness().use { h ->
            val count = h.wire.sent.size
            assertFalse(h.session.buyItem(9, "WITHERED_BRANCH")); assertFalse(h.session.buyItem(3, "unknown"))
            h.wire.emit("Snapshot", payload(active = "BLACK"), 2); assertFalse(h.session.buyItem(3, "WITHERED_BRANCH"))
            h.wire.emit("Snapshot", payload(gold = 1), 3); assertFalse(h.session.buyItem(3, "WITHERED_BRANCH"))
            h.wire.emit("Snapshot", payload(items(stock = 0)), 4); assertFalse(h.session.buyItem(3, "WITHERED_BRANCH"))
            h.wire.emit("Snapshot", payload(items("[\"WITHERED_BRANCH\",\"GINSENGS_ROOT\",\"WITHERED_BRANCH\"]")), 5); assertFalse(h.session.buyItem(3, "WITHERED_BRANCH"))
            h.wire.emit("Snapshot", payload(finished = true), 6); assertFalse(h.session.buyItem(3, "WITHERED_BRANCH"))
            h.wire.emit("Snapshot", payload(null), 7); assertFalse(h.session.buyItem(3, "WITHERED_BRANCH"))
            assertEquals(count, h.wire.sent.size)
            h.wire.emit("Snapshot", payload(), 8); h.buy(); assertTrue(h.session.buyPending)
            h.session.connect(); assertFalse(h.session.buyPending); assertFalse(h.session.canBuyItem(3, "WITHERED_BRANCH"))
        }
    }

    @Test fun boardItemsUseOnlyServerProjectionAndDisappearWhenOmitted() {
        val placed = items().dropLast(1) + """, "branches":[{"owner":"BLACK","position":{"row":3,"column":4},"expires_on_turn":7}],
            "sights":[{"owner":"WHITE","position":{"row":1,"column":2},"expires_on_turn":9}]}"""
        val decoded = state(2, placed)
        assertEquals(OnlineSquare(3,4), decoded.items.branches.single().square)
        assertEquals(OnlineSide.BLACK, decoded.items.branches.single().owner)
        assertEquals(9L, decoded.items.sights.single().expiresOnTurn)
        assertTrue(state(3).items.sights.isEmpty())
        assertTrue(state(3).items.branches.isEmpty())
        try { (decoded.items.sights as MutableList).clear(); fail("Mutable sights") } catch (_: UnsupportedOperationException) {}
    }

    @Test fun castThenUseItemThenMoveWithoutReselectingTheHero() {
        Harness().use { h ->
            val session = h.session
            val inventory = items("[\"GINSENGS_ROOT\",null,null]")
            val ability = """{"id":"HOOK","display_name":"Hook","selection":"SQUARE","available":true}"""
            val ready = payload(inventory).replaceFirst("\"id\":3", "\"id\":3,\"abilities\":[$ability]")
            fun request(type: String, version: Long): String {
                val sent = JsonReader().parse(h.wire.sent.last())
                assertEquals(type, sent.getString("type"))
                assertEquals(version, sent.getLong("expected_version"))
                assertEquals(3, sent.get("payload").getInt("piece_id"))
                return sent.getString("request_id")
            }
            h.wire.emit("Snapshot", ready, 2)
            session.select(3)
            session.selectAbility("HOOK")
            h.wire.emit("AbilityTargets", """{"piece_id":3,"ability_id":"HOOK","targets":[{"row":7,"column":0}]}""",
                2, request("GetAbilityTargets", 2))
            session.chooseAbilitySquare(OnlineSquare(7, 0))
            request("CastAbility", 2)
            assertEquals(3, session.selectedPiece)
            assertNull(session.selectedAbility)
            assertTrue(session.targets.isEmpty())

            h.wire.emit("Snapshot", payload(inventory), 3)
            val oldQuery = request("GetTargets", 3)
            assertTrue(session.selectItem(0))
            request("UseItem", 3)
            assertEquals(3, session.selectedPiece)
            assertNull(session.selectedItemSlot)
            h.wire.emit("Snapshot", payload(), 4)
            val freshQuery = request("GetTargets", 4)
            val moves = """{"piece_id":3,"targets":[{"row":1,"column":0}]}"""
            h.wire.emit("Targets", moves, 3, oldQuery)
            assertTrue(session.targets.isEmpty())
            h.wire.emit("Targets", moves, 4, freshQuery)
            assertNotNull(session.move(OnlineSquare(1, 0)))
            request("MovePiece", 4)
            val moved = payload().replace("\"move_used\":false", "\"move_used\":true")
                .replaceFirst("\"row\":0", "\"row\":1")
            h.wire.emit("Snapshot", moved, 5)
            assertEquals(3, session.selectedPiece)
            assertTrue(session.targets.isEmpty())
            assertFalse(session.targetsPending)
            h.wire.emit("Snapshot", payload(active = "BLACK"), 6)
            assertNull(session.selectedPiece)
        }
    }

    @Test fun sandboxKeepsTheMovedHeroForAnInstantSkillAndItem() {
        val inventory = items("[\"GINSENGS_ROOT\",null,null]")
        val ability = """{"id":"shiva.rebirth","display_name":"Samsara","selection":"NONE","available":true}"""
        val sandbox = """{"enabled":true,"catalog":[{"body":"ROOK","hero_id":"SHIVA","title":"Shiva"}]}"""
        val initial = payload(inventory)
            .replaceFirst("{", "{\"sandbox\":$sandbox,")
            .replaceFirst("\"hero_id\":\"PUDGE\"", "\"hero_id\":\"SHIVA\",\"abilities\":[$ability]")
        val moved = initial.replace("\"move_used\":false", "\"move_used\":true")
            .replaceFirst("\"row\":0", "\"row\":1")
        Harness(sandbox = true, initial = initial).use { h ->
            val session = h.session
            session.select(3)
            val query = JsonReader().parse(h.wire.sent.last()).getString("request_id")
            h.wire.emit("Targets", """{"piece_id":3,"targets":[{"row":1,"column":0}]}""", 1, query)
            assertNotNull(session.move(OnlineSquare(1, 0)))
            h.wire.emit("Snapshot", moved, 2)
            session.selectAbility("shiva.rebirth")
            assertEquals("CastAbility", JsonReader().parse(h.wire.sent.last()).getString("type"))
            assertNull(session.selectedAbility)
            h.wire.emit("Snapshot", moved.replace("\"available\":true", "\"available\":false"), 3)
            assertTrue(session.selectItem(0))
            assertEquals("UseItem", JsonReader().parse(h.wire.sent.last()).getString("type"))
            assertEquals(3, session.selectedPiece)
            h.wire.emit("Snapshot", moved.replace("\"finished\":false", "\"finished\":true"), 4)
            assertTrue(session.connected)
            assertNull(session.selectedPiece)
        }
    }

    @Test fun itemReplyRespectsManualChangesAndRemovedPieces() {
        for (next in listOf(null, 9, 3)) Harness().use { h ->
            h.wire.emit("Snapshot", payload(items("[\"GINSENGS_ROOT\",null,null]")), 2)
            h.session.select(3)
            assertTrue(h.session.selectItem(0))
            if (next == null) h.session.clearSelection()
            if (next == 9) h.session.select(9)
            val updated = if (next == 3) payload().replace("\"id\":3", "\"id\":4") else payload()
            h.wire.emit("Snapshot", updated, 3)
            assertEquals(next?.takeIf { it == 9 }, h.session.selectedPiece)
            assertFalse(h.session.targetsPending)
        }
    }

    @Test fun placementQueriesServerTargetsAndWaitsForConfirmedUse() {
        Harness().use { h ->
            h.wire.emit("Snapshot", payload(items("[\"WITHERED_BRANCH\",null,null]")), 2)
            h.session.select(3)
            val moveQuery = JsonReader().parse(h.wire.sent.last()).getString("request_id")
            assertTrue(h.session.selectItem(0))
            val query = JsonReader().parse(h.wire.sent.last())
            assertEquals("GetItemTargets", query.getString("type"))
            assertEquals(0, query.get("payload").getInt("slot"))
            val targets = """{"piece_id":3,"slot":0,"targets":[{"row":0,"column":1}]}"""
            h.wire.emit("Targets", """{"piece_id":3,"targets":[{"row":4,"column":4}]}""", 2, moveQuery)
            assertTrue(h.session.targets.isEmpty())
            h.wire.emit("ItemTargets", targets.replace("\"slot\":0", "\"slot\":1"), 2, query.getString("request_id"))
            assertTrue(h.session.targets.isEmpty())
            h.wire.emit("ItemTargets", targets, 2, query.getString("request_id"))
            assertEquals(listOf(OnlineSquare(0,1)), h.session.targets)
            assertFalse(h.session.useSelectedItem(OnlineSquare(7,7)))
            val before = h.session.state
            assertTrue(h.session.useSelectedItem(OnlineSquare(0,1)))
            val use = JsonReader().parse(h.wire.sent.last())
            assertEquals("UseItem", use.getString("type"))
            assertEquals(2L, use.getLong("expected_version"))
            assertEquals(3, use.get("payload").getInt("piece_id"))
            assertEquals(0, use.get("payload").getInt("slot"))
            assertEquals(1, use.get("payload").get("target").getInt("column"))
            assertSame(before, h.session.state)
            assertNull(h.session.selectedItemSlot)
            assertEquals(3, h.session.selectedPiece)
            assertTrue(h.session.targets.isEmpty())
        }
    }

    @Test fun itemSelectionCancelsAndLateTargetsCannotRestoreIt() {
        Harness().use { h ->
            h.wire.emit("Snapshot", payload(items("[\"WITHERED_BRANCH\",null,null]")), 2)
            h.session.select(3); assertTrue(h.session.selectItem(0))
            val request = JsonReader().parse(h.wire.sent.last()).getString("request_id")
            h.session.clearSelection()
            h.wire.emit("ItemTargets", """{"piece_id":3,"slot":0,"targets":[{"row":0,"column":1}]}""", 2, request)
            assertNull(h.session.selectedItemSlot); assertTrue(h.session.targets.isEmpty())
            assertFalse(h.session.useSelectedItem(OnlineSquare(0,1)))
            h.session.select(9); assertFalse(h.session.selectItem(0))
        }
    }

    @Test fun itemUseRespectsTurnAndPassiveItemsAndServerBudget() {
        Harness().use { h ->
            val ready = items("[\"GINSENGS_ROOT\",null,null]")
            h.wire.emit("Snapshot", payload(ready, active = "BLACK"), 2)
            h.session.select(3); assertFalse(h.session.selectItem(0))
            h.wire.emit("Snapshot", payload(ready.dropLast(1) + ",\"item_use_used\":true}"), 3)
            h.session.select(3); assertFalse(h.session.selectItem(0))
            h.wire.emit("Snapshot", payload(ready), 4)
            h.session.select(3); assertTrue(h.session.selectItem(0))
            val use = JsonReader().parse(h.wire.sent.last())
            assertEquals("UseItem", use.getString("type")); assertNull(use.get("payload").get("target"))
        }
    }

    private fun revealedSights() = items().dropLast(1) + """, "sights":[{"owner":"BLACK","position":{"row":0,"column":1},"expires_on_turn":7}]}"""

    @Test fun sightAttackQueriesServerAndSendsStationaryDestroyOnlyForConfirmedTarget() {
        Harness().use { h ->
            h.wire.emit("Snapshot", payload(revealedSights()),2)
            h.session.select(3)
            val oldRequest = JsonReader().parse(h.wire.sent.last()).getString("request_id")
            assertTrue(h.session.canSelectSightAttack()); assertTrue(h.session.selectSightAttack())
            val query = JsonReader().parse(h.wire.sent.last())
            assertEquals("GetSightTargets",query.getString("type")); assertEquals(3,query.get("payload").getInt("piece_id"))
            h.wire.emit("Targets", """{"piece_id":3,"targets":[{"row":7,"column":0}]}""",2,oldRequest)
            assertTrue(h.session.targets.isEmpty())
            val answer = """{"piece_id":3,"targets":[{"row":0,"column":1}]}"""
            h.wire.emit("SightTargets",answer,1,query.getString("request_id"))
            assertTrue(h.session.targets.isEmpty())
            h.wire.emit("SightTargets",answer,2,query.getString("request_id"))
            assertEquals(listOf(OnlineSquare(0,1)),h.session.targets)
            val sentBeforeMove = h.wire.sent.size
            h.session.move(OnlineSquare(0,1))
            assertEquals(sentBeforeMove,h.wire.sent.size)
            assertFalse(h.session.destroySight(OnlineSquare(7,7)))
            val before = h.session.state
            assertTrue(h.session.destroySight(OnlineSquare(0,1)))
            val strike = JsonReader().parse(h.wire.sent.last())
            assertEquals("DestroySight",strike.getString("type")); assertEquals(2L,strike.getLong("expected_version"))
            assertEquals(3,strike.get("payload").getInt("piece_id"))
            assertEquals(1,strike.get("payload").get("target").getInt("column"))
            assertSame(before,h.session.state); assertFalse(h.session.destroyingSight)
            assertEquals(3, h.session.selectedPiece); assertTrue(h.session.targets.isEmpty())
        }
    }

    @Test fun sightAttackCannotTargetHiddenOrOwnSightAndRespectsMoveBudgetAndCancel() {
        Harness().use { h ->
            h.session.select(3); assertFalse(h.session.selectSightAttack())
            h.wire.emit("Snapshot",payload(revealedSights().replace("\"owner\":\"BLACK\"","\"owner\":\"WHITE\"")),2)
            h.session.select(3); assertFalse(h.session.selectSightAttack())
            h.wire.emit("Snapshot",payload(revealedSights()).replace("\"move_used\":false","\"move_used\":true"),3)
            h.session.select(3); assertFalse(h.session.selectSightAttack())
            h.wire.emit("Snapshot",payload(revealedSights()),4)
            h.session.select(9); assertFalse(h.session.selectSightAttack())
            h.session.select(3); assertTrue(h.session.selectSightAttack())
            val request = JsonReader().parse(h.wire.sent.last()).getString("request_id")
            h.session.clearSelection()
            h.wire.emit("SightTargets","""{"piece_id":3,"targets":[{"row":0,"column":1}]}""",4,request)
            assertFalse(h.session.destroyingSight); assertTrue(h.session.targets.isEmpty())
        }
    }

    @Test fun revisedPricesUseConfirmedCatalogAndHalfGoldAffordability() {
        for ((itemId, price) in listOf("WITHERED_BRANCH" to 2, "PIRATES_SIGHT" to 3, "POCKET_WARRIOR" to 5)) {
            Harness().use { h ->
                val entry = """[{"item_id":"$itemId","name":"$itemId","price":$price,"targeted":true}]"""
                val shop = items().replace(catalog, entry)
                h.wire.emit("Snapshot", payload(shop, gold = price * 2 - 1), 2)
                assertFalse(h.session.canBuyItem(3, itemId))
                h.wire.emit("Snapshot", payload(shop, gold = price * 2), 3)
                assertTrue(h.session.canBuyItem(3, itemId))
                assertEquals(price, h.session.state!!.items.catalog.single().price)
            }
        }
        Harness().use { h ->
            // Старая партия может прислать прежнюю цену: справка её не переопределяет.
            h.wire.emit("Snapshot", payload(items(), gold = 2), 2)
            assertTrue(h.session.canBuyItem(3, "WITHERED_BRANCH"))
        }
    }

}

