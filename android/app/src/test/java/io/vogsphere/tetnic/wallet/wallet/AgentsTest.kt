package io.vogsphere.tetnic.wallet.wallet

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

/** An agent is a key. The page says what the phone knows, and says the gaps. */
class AgentsTest
{
    private fun key(label: String, revoked: Boolean = false, money: List<KeyBalance.Left> = emptyList()) =
            KeyRow("h-$label", label, "me@tetnic", 1L, revoked, self = true, roles = listOf("user"),
                    calls = 0, read = 0, written = 0, money = money)

    private fun usage(label: String, tokensIn: List<Long>, tokensOut: List<Long>, calls: List<Long>) =
            TokenUsage(label, label, "user", listOf("10:00", "11:00"), tokensIn, tokensOut, calls, emptyMap(), emptyMap(), emptyList())

    @Test fun anAgentIsItsKeyAndSpendsWhatTheKeySpent()
    {
        val rows = Agents.of("amd5900",
                listOf(key("prax"), key("garkbit")),
                listOf(usage("prax", listOf(1000, 2000), listOf(500, 500), listOf(3, 4))))
        assertEquals(2, rows.size)
        val prax = rows.first { it.name == "prax" }
        assertEquals("the sums are made on the phone, from the hours", 4000L, prax.spent)
        assertEquals(7L, prax.calls)
        assertEquals("an agent with no usage answer is a gap, not zero", null, rows.first { it.name == "garkbit" }.spent)
        assertEquals("prax · 4.0 k tokens · 7 calls", Agents.words(prax))
    }

    @Test fun theMissingAreNamed()
    {
        val rows = Agents.of("amd5900", listOf(key("prax"), key("garkbit")), listOf(usage("prax", listOf(1), listOf(1), listOf(1))))
        assertEquals("2 agents — no answer from: garkbit", Agents.countedWords(rows))
        assertEquals("garkbit · no answer from amd5900", Agents.words(rows.first { it.name == "garkbit" }))
    }

    @Test fun twoCurrenciesAreNeverAddedAndARevokedKeySaysSo()
    {
        val money = listOf(KeyBalance.Left("GRK", BigDecimal("12.50")), KeyBalance.Left("BTC", BigDecimal("0.0004")))
        val rows = Agents.of("amd5900", listOf(key("prax", money = money), key("old", revoked = true)), emptyList())
        assertEquals("prax · no answer from amd5900 · 12.5 GRK · 0.0004 BTC", Agents.words(rows.first { it.name == "prax" }))
        assertEquals("old · revoked", Agents.words(rows.first { it.name == "old" }))
    }

    @Test fun noAgentsSaysWhatToDo()
    {
        assertEquals("No agents with a key of their own yet. An agent is a key: give one a key and it shows here.",
                Agents.sentence(emptyList()))
        val rows = Agents.of("amd5900", listOf(key("prax")), listOf(usage("prax", listOf(1), listOf(1), listOf(1))))
        assertEquals("1 agents, on 1 machine(s).", Agents.sentence(rows))
    }
}
