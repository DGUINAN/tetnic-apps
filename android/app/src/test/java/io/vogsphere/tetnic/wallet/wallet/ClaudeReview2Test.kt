package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Test

/** Claude's review of the pure parts, 2026-12-20. Each test is the rule he named, and was red before the fix. */
class ClaudeReview2Test
{
    // 1) a listed model with no doorman is awake, not "does not say"
    @Test fun aModelWithNoDoormanIsAwake()
    {
        val plain = EngineInfo.of("""{"data":[{"id":"garkbit","object":"model","owned_by":"tetnic"}]}""")
        assertEquals("no doorman = never sleeps", true, plain.awake)
        assertEquals("garkbit · running", plain.words())
        // null is only for a tetnic that did not answer, or lists nothing
        assertEquals(null, EngineInfo.of("""{"data":[]}""").awake)
        assertEquals(null, EngineInfo.of("not json").awake)
        assertEquals(null, EngineInfo.of("""{"error":"unreachable"}""").awake)
    }

    // 2) several engines: the big one and Jag's small one
    @Test fun everyModelGetsItsOwnLine()
    {
        val list = EngineInfo.all("""{"data":[
            {"id":"garkbit","asleep":false},
            {"id":"lfm3-1.7b","asleep":true,"waking":true,"wake_seconds":41}]}""")
        assertEquals(2, list.size)
        assertEquals("garkbit · running", list[0].words())
        assertEquals("lfm3-1.7b · waking (the last start took 41 s)", list[1].words())
        assertEquals("of() is the first line, for a card that shows one", "garkbit · running", EngineInfo.of("""{"data":[{"id":"garkbit","asleep":false}]}""").words())
    }

    // 3) an unreported reach is not "in touch"
    @Test fun unreportedReachIsNamedApartAndTheOwnSeatIsMarked()
    {
        val seats = Status.seats("""{"members":[
            {"id":"selfselfself1","self":true},
            {"id":"touchtouch1","self":false,"in_touch":true},
            {"id":"offoffoff1","self":false,"in_touch":false}]}""")
        assertEquals("1 of 3 seats in touch — not in touch: offoffoff1 — reach not reported: selfselfse",
                Status.countedWords(seats))
        assertEquals("selfselfse · this tetnic · reach not reported", seats[0].words())
    }

    // 4) money that is negative, and money too small to show
    @Test fun debtIsShownAndTinyAmountsSayUnder()
    {
        assertEquals("-12.5", Groups.coinAmount(-12.5))
        assertEquals("under 0.000001", Groups.coinAmount(0.0000001))
        assertEquals("0", Groups.coinAmount(0.0))
        assertEquals("12.5", Groups.coinAmount(12.5))
    }

    // 5) two keys with the same label: the usage cannot be attributed
    private fun key(label: String, hash: String) = KeyRow(hash, label, "me@tetnic", 1L, false, self = true,
            roles = listOf("user"), calls = 0, read = 0, written = 0)

    private fun usage(label: String, tokens: Long) = TokenUsage(label, label, "user", listOf("10:00"),
            listOf(tokens), listOf(0L), listOf(0L), emptyMap(), emptyMap(), emptyList())

    @Test fun aRepeatedLabelIsAGapNotTheSameNumbersTwice()
    {
        val rows = Agents.of("amd5900", listOf(key("prax", "h1"), key("prax", "h2")), listOf(usage("prax", 1000)))
        assertEquals(2, rows.size)
        assertEquals("the usage cannot be split between two keys of the same name", null, rows[0].spent)
        assertEquals(null, rows[1].spent)
        // A unique label still joins, and a hash join works when the usage carries one.
        val one = Agents.of("amd5900", listOf(key("garkbit", "h3")), listOf(usage("garkbit", 500)))
        assertEquals(500L, one[0].spent)
    }
}
