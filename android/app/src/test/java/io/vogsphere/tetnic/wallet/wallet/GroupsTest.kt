package io.vogsphere.tetnic.wallet.wallet

import io.vogsphere.tetnic.wallet.data.KeychainGroup
import org.junit.Assert.assertEquals
import org.junit.Test

/** The rules of `Views.tex` that this page is made of: a gap is a gap, the missing are named, currencies are never added. */
class GroupsTest
{
    private fun answer(host: String, group: String, reached: Boolean) = Answer(
            entry = host, host = host, name = host, group = group, curves = emptyList(),
            at = 1_767_000_000L, reached = reached)

    private val home = KeychainGroup("aabbccdd-1", listOf())
    private val work = KeychainGroup("ffee0011-2", listOf())

    @Test fun aGroupWithNothingAnsweredIsAGapNotAZero()
    {
        val rows = Groups.of(listOf(home), listOf(answer("host1", "aabbccdd-1", false), answer("host2", "aabbccdd-1", false)))
        assertEquals(1, rows.size)
        val row = rows[0]
        assertEquals("0 of 2", "${row.reached} of ${row.total}")
        assertEquals("R2: the missing are named", listOf("host1", "host2"), row.missing)
        assertEquals("0 of 2 — not reached: host1, host2", Groups.countedWords(row))
        assertEquals("R1: no money is not zero money", "no trades seen", Groups.moneyWords(row))
    }

    @Test fun twoGroupsAreNeverAddedTogether()
    {
        val rows = Groups.of(listOf(home, work),
                listOf(answer("host1", "aabbccdd-1", true), answer("host9", "ffee0011-2", false)))
        assertEquals(2, rows.size)
        assertEquals("AABBC", Groups.nameOf("aabbccdd-1"))
        assertEquals("AABBC", rows[0].name)
        assertEquals("one answering here", 1, rows[0].reached)
        assertEquals("and nobody reached there", 0, rows[1].reached)
        assertEquals("2 groups, 1 of 2 machines answering.", Groups.sentence(rows))
        // R4: each group's money is its own; the page has no line that adds two groups.
        val withMoney = rows[0].copy(balances = listOf("GRK" to 12.0, "BTC" to 0.0004))
        assertEquals("12 GRK · 0.0004 BTC", Groups.moneyWords(withMoney))
    }

    @Test fun aGroupWithNoKeysIsStillARow()
    {
        val rows = Groups.of(listOf(home), emptyList())
        assertEquals("the phone has the group and sees nothing in it", 0, rows[0].total)
        assertEquals("0 of 0", Groups.countedWords(rows[0]))
    }

    @Test fun oneGroupSaysItPlainly()
    {
        val rows = Groups.of(listOf(home), listOf(answer("host1", "aabbccdd-1", true)))
        assertEquals("One group, 1 of 1 machines answering.", Groups.sentence(rows))
        assertEquals("no groups at all", "No groups yet. Add a tetnic and its group shows here.", Groups.sentence(emptyList()))
    }
}
