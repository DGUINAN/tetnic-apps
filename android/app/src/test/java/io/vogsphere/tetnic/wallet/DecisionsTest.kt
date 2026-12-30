package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.wallet.Decisions
import io.vogsphere.tetnic.wallet.wallet.KeyBalance
import io.vogsphere.tetnic.wallet.wallet.Need
import io.vogsphere.tetnic.wallet.wallet.QueuedMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class DecisionsTest {
    // The answer of GET /api/decisions as the tetnic writes it.
    private val json = """{"count":4,"decisions":[
        {"kind":"towel","what":"Install towel pages","block":9,"open":false},
        {"kind":"memory","what":"","block":8,"whenUtc":1797480000000,"by":"eddie","link":"/memory#${"c".repeat(64)}","id":"${"c".repeat(64)}","open":true},
        {"kind":"memory","what":"Order of the members","block":7,"whenUtc":1797470000000,"by":"eddie","link":"/memory#${"b".repeat(64)}","id":"${"b".repeat(64)}","open":false},
        {"kind":"devkey","what":"Developer key AA11 may sign blockchain memories","block":6,"by":"3","link":"/admin/models#keys","open":false}],"unread":["towels"]}"""

    @Test fun list() {
        val all = Decisions.parse(json)
        assertEquals(listOf(9L, 8L, 7L, 6L), all.map { it.block })
        val (towel, open, memory, key) = all
        assertNull("a time the chain does not give stays unknown", towel.whenMs); assertEquals("", towel.by); assertEquals("", towel.id)
        assertEquals(1797470000000L, memory.whenMs); assertEquals("eddie", memory.by); assertEquals("b".repeat(64), memory.id); assertEquals("Order of the members", memory.title)
        assertTrue(open.open); assertEquals("A proposal, not decided yet", open.title)
        assertEquals("developer key", Decisions.kindWord(key)); assertEquals("towel", Decisions.kindWord(towel))
        assertEquals(4, all.map { it.key }.toSet().size)
        assertEquals(listOf(8L), Decisions.chosen(all, 1).map { it.block }); assertEquals(3, Decisions.chosen(all, 2).size); assertEquals(4, Decisions.chosen(all, 0).size)
        assertEquals(listOf("towels"), Decisions.unread(json)); assertTrue(Decisions.unread("""{"decisions":[]}""").isEmpty())
        assertTrue(Decisions.parse("{}").isEmpty())
    }

    private fun left(amount: String, loaded: String) = KeyBalance.Left("TET", BigDecimal(amount), BigDecimal(loaded))
    private fun message(toMe: Boolean?, delivered: Boolean) = QueuedMessage("c1", "m", "reef", "message", "hello", 1L, delivered, toMe)

    @Test fun whatNeedsYou() {
        val keys = listOf(
            Triple("a", "laptop", KeyBalance(null, null, listOf(left("0", "50")), emptyList())),              // nothing pays
            Triple("b", "reef", KeyBalance("value", null, listOf(left("4", "50")), emptyList())),             // under a tenth
            Triple("c", "phone", KeyBalance("value", null, listOf(left("40", "50")), emptyList())),           // fine
            Triple("d", "guest", KeyBalance(null, "another group", emptyList(), emptyList())),                // nothing is known here
            Triple("e", "new", null),                                                                        // not read yet
            Triple("f", "planned", KeyBalance("plan", null, listOf(left("1", "50")), listOf(KeyBalance.Plan("Family", false, null)))))
        val needs = Decisions.needs(keys, listOf(message(true, false), message(true, true), message(false, false), message(null, false)), Decisions.parse(json))
        assertEquals(listOf(Need.Kind.KeyEmpty, Need.Kind.KeyLow, Need.Kind.Messages, Need.Kind.Proposals), needs.map { it.kind })
        assertEquals("laptop is used up", needs[0].title); assertEquals("a", needs[0].tetnic)
        assertEquals("reef runs low", needs[1].title)
        assertEquals("A message to you waits", needs[2].title)
        assertEquals("A proposal is open in the group", needs[3].title)
        assertTrue(Decisions.needs(keys.drop(2), emptyList(), emptyList()).isEmpty())
        assertEquals(Need.Kind.SweepFailed, Decisions.needs(emptyList(), emptyList(), emptyList(), listOf("Savings")).single().kind)
        assertFalse(Decisions.needs(keys, emptyList(), emptyList()).any { it.kind == Need.Kind.Messages })
    }
}
