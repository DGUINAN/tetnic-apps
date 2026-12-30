package io.vogsphere.tetnic.wallet.deepthink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tests use the example from `app-data-2026-12-20.md` — the format Claude and the app agree on — plus a case
 * with a failed mind. The rule they guard is the one the design repeats: no invented movement.
 */
class DeepThinkTest
{
    private val example = """
    { "now": 1797739000123,
      "seats": { "total": 16, "free": 12 },
      "openings": [
        { "id": "dt-7", "model": "garkbit", "started": 1797738990000, "open": true, "depth": 1,
          "question": "first 200 characters of the question",
          "minds": [
            { "number": 1, "role": "", "state": "thinking", "words": "", "tokens": 812, "parent": 0 },
            { "number": 2, "role": "Find what is wrong with the obvious answer", "state": "thinking",
              "words": "last line it wrote, at most 120 characters", "tokens": 2310, "parent": 1 },
            { "number": 3, "role": "...", "state": "done", "words": "its conclusion, first 120 characters", "tokens": 1904, "parent": 1 }
          ] } ] }
    """.trimIndent()

    @Test fun theExampleFromTheNoteParses()
    {
        val live = DeepThinkWire.parse(example)
        assertTrue(live.supported)
        assertEquals(1797739000123L, live.now)
        assertEquals(16, live.seatsTotal)
        assertEquals(12, live.seatsFree)
        assertEquals(1, live.openings.size)
        val minds = live.openings[0].minds
        assertEquals(listOf(1, 2, 3), minds.map { it.number })
        assertEquals(MindState.Thinking, minds[0].state)
        assertEquals(MindState.Done, minds[2].state)
        assertEquals("the mind that opened this one", 1, minds[1].parent)
        assertEquals("the words are the last line it wrote", "last line it wrote, at most 120 characters", minds[1].words)
    }

    @Test fun anUnknownStateIsDrawnAsThinkingAndAFailedMindIsAFailedMind()
    {
        val failed = """
        { "now": 1797739001123, "seats": { "total": 16, "free": 13 },
          "openings": [ { "id": "dt-7", "model": "garkbit", "started": 1797738990000, "open": true, "depth": 1,
            "question": "q",
            "minds": [
              { "number": 1, "role": "", "state": "thinking", "words": "", "tokens": 900, "parent": 0 },
              { "number": 2, "role": "r", "state": "failed", "words": "the engine refused", "tokens": 2310, "parent": 1 },
              { "number": 4, "role": "r", "state": "dreaming", "words": "", "tokens": 10, "parent": 1 } ] } ] }
        """.trimIndent()
        val live = DeepThinkWire.parse(failed)
        assertEquals(MindState.Failed, live.openings[0].minds[1].state)
        assertEquals("an unknown state is drawn as thinking, not dropped",
                MindState.Thinking, live.openings[0].minds[2].state)
    }

    @Test fun theCurveIsTheDifferenceOfTwoAnswersAndNothingElse()
    {
        val before = DeepThinkWire.parse(example)
        val after = DeepThinkWire.parse(example.replace("\"now\": 1797739000123", "\"now\": 1797739001123")
                .replace("\"tokens\": 812", "\"tokens\": 1012")
                .replace("\"tokens\": 2310", "\"tokens\": 2510"))
        val speed = tokensPerSecond(before, after)
        assertEquals("200 tokens in one second", 200.0, speed["dt-7#1"]!!, 0.001)
        assertEquals(200.0, speed["dt-7#2"]!!, 0.001)
        assertTrue("a mind whose tokens did not move has no curve", !speed.containsKey("dt-7#3"))
    }

    @Test fun noSecondAnswerMeansNoCurve()
    {
        val live = DeepThinkWire.parse(example)
        assertEquals("one answer is not a movement", emptyMap<String, Double>(), tokensPerSecond(null, live))
        val sameClock: Map<String, Double> = tokensPerSecond(live, live)
        assertEquals("a clock that did not move is not a speed", emptyMap<String, Double>(), sameClock)
        // Tokens only grow: a fall is a new session, and the page draws no negative line.
        val fell = DeepThinkWire.parse(example.replace("\"tokens\": 2310", "\"tokens\": 100"))
        assertTrue("no negative speed", tokensPerSecond(live, fell).values.none { it < 0.0 })
    }

    @Test fun aTetnicThatCannotDoItSaysSo()
    {
        val old = DeepThinkWire.parse("""{"error":"not found"}""")
        assertEquals(false, old.supported)
        assertTrue(explain(old, asked = false).contains("cannot do deep thinking yet"))
        val empty = DeepThinkWire.parse("""{"now": 1, "seats": {"total": 16, "free": 16}, "openings": []}""")
        assertTrue("the page tells a person what to do", explain(empty).contains("!deepthink"))
        assertTrue(explain(DeepThinkWire.parse(example)).contains("lights up"))
    }

    // ── Claude's review, 2026-12-20 ───────────────────────────────────────────────────────────────
    @Test fun twoOpeningsDoNotShareAMindNumber()
    {
        val two = """
        { "now": 1797739001123, "seats": { "total": 16, "free": 10 },
          "openings": [
            { "id": "dt-7", "model": "garkbit", "started": 1, "open": true, "depth": 1, "question": "q",
              "minds": [ { "number": 1, "role": "", "state": "thinking", "words": "", "tokens": 100, "parent": 0 } ] },
            { "id": "dt-8", "model": "garkbit", "started": 1, "open": true, "depth": 2, "question": "q2",
              "minds": [ { "number": 1, "role": "", "state": "thinking", "words": "", "tokens": 900, "parent": 0 } ] } ] }
        """.trimIndent()
        val before = DeepThinkWire.parse(two.replace("1797739001123", "1797739000123")
                .replace("\"tokens\": 100", "\"tokens\": 0").replace("\"tokens\": 900", "\"tokens\": 0"))
        val speed: Map<String, Double> = tokensPerSecond(before, DeepThinkWire.parse(two))
        assertEquals("keyed by the opening and the mind", setOf("dt-7#1", "dt-8#1"), speed.keys)
        assertEquals(100.0, speed["dt-7#1"]!!, 0.001)
        assertEquals(900.0, speed["dt-8#1"]!!, 0.001)
    }

    @Test fun beforeTheFirstAnswerThePageSaysItIsAsking()
    {
        val nothing = DeepThinkLive(0L, 0, 0, emptyList(), supported = false)
        assertTrue(explain(nothing, asked = true).contains("Asking the tetnic"))
        assertTrue(explain(nothing, asked = false).contains("cannot do deep thinking yet"))
    }

    // ── The shape as the server writes it (the tetnic) ──────────
    @Test fun theShapeTheServerWritesIsTheShapeThePageReads()
    {
        // Written from the server's source, not from the note: `mind(1, 0, "", "waiting", "", 0)` for the session
        // itself, `seats` only when the engine reports them, `open` from `ended == 0`. A field invented in a test
        // is a field the page will not find on a real member (Claude's lesson, 2026-12-20).
        val server = """
        { "now": 1797742000000,
          "seats": { "total": 16, "free": 14 },
          "openings": [ { "id": "dt-1", "model": "garkbit", "started": 1797741990000, "open": true, "depth": 2,
            "question": "What is the cheapest way to reach 10 GBit/s on the exchange?",
            "minds": [
              { "number": 1, "parent": 0, "role": "", "state": "waiting", "words": "", "tokens": 0 },
              { "number": 2, "parent": 1, "role": "Find what is wrong with the obvious answer", "state": "thinking",
                "words": "the obvious answer is the GPU", "tokens": 1204 },
              { "number": 3, "parent": 1, "role": "What does the group gain", "state": "method",
                "words": "measured on the member", "tokens": 88 },
              { "number": 4, "parent": 2, "role": "Counter", "state": "failed", "words": "engine refused", "tokens": 0 } ] } ] }
        """.trimIndent()
        val live = DeepThinkWire.parse(server)
        assertTrue(live.supported)
        val minds = live.openings[0].minds
        assertEquals(listOf(1, 2, 3, 4), minds.map { it.number })
        assertEquals(MindState.Waiting, minds[0].state)
        assertEquals(MindState.Method, minds[2].state)
        assertEquals(MindState.Failed, minds[3].state)
        assertEquals(2, minds[3].parent)
        assertEquals(14, live.seatsFree)
        // The session mind has no tokens yet: no speed, and the page draws no line for it.
        val later = DeepThinkWire.parse(server.replace("1797742000000", "1797742001000")
                .replace("\"tokens\": 1204", "\"tokens\": 1604"))
        val speed: Map<String, Double> = tokensPerSecond(live, later)
        assertEquals(mapOf("dt-1#2" to 400.0), speed)
    }

    @Test fun seatsMayBeAbsentAndThePageStillWorks()
    {
        val noSeats = DeepThinkWire.parse("""{"now": 5, "openings": []}""")
        assertTrue(noSeats.supported)
        assertEquals(0, noSeats.seatsTotal)
    }

    @Test fun theHistoryKeepsTheLastSixtySamplesAndNoMore()
    {
        val h = SpeedHistory(keep = 60)
        var previous: DeepThinkLive? = null
        for (i in 0 until 70)
        {
            val body = """{"now": ${1797742000000L + i * 1000}, "openings": [{"id": "dt-1", "model": "m",
              "started": 0, "open": true, "depth": 1, "question": "q",
              "minds": [ { "number": 2, "parent": 1, "role": "r", "state": "thinking", "words": "", "tokens": ${i * 100} } ]}]}"""
            val live = DeepThinkWire.parse(body)
            h.add(previous, live)
            previous = live
        }
        val samples = h.history("dt-1#2")
        assertEquals("the window is 60 samples", 60, samples.size)
        assertEquals("the newest sample is the last", 100.0, samples.last(), 0.001)
        assertEquals("the oldest kept is the 10th measurement", 100.0, samples.first(), 0.001)
    }
}
