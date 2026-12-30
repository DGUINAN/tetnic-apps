package io.vogsphere.tetnic.wallet.research

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * The test data is the server's own answer, recorded from the tetnic test (Claude, 2026-12-20):
 * `deepthink-log.json` and `deepthink-live.json`, copied into `app/src/test/resources/research/`. The handmade
 * payload is gone — it had the types wrong, and a test built on a guess proves the guess, not the server.
 */
class DeepThinkLogTest
{
    private fun resource(name: String): String =
            File("src/test/resources/research/$name").readText()

    private val log = DeepThinkLog.of(resource("deepthink-log.json"))!!

    @Test fun theRecordedAnswerParsesAsTheServerWritesIt()
    {
        assertEquals("dt-22", log.id)
        assertEquals("Is the reef alive?", log.question)
        assertEquals(3, log.minds.size)
        val two = log.minds[0]
        assertEquals("the memory", two.reasons)                       // a text, not a list
        assertEquals(80, two.sure)                                    // a number 0..100
        assertEquals("mind 2 · Argue for the best answer. · 80 % sure · 2 tokens", two.words())
        assertEquals(listOf("call", "result", "call"), two.log.map { it.kind })
    }

    @Test fun theLogLinesCarryThePortalSNames()
    {
        val line = log.minds[0].log.first()
        assertEquals("Calls", line.kindWords())
        assertEquals("Thinks", LogLine("thinks", 0L, "x").kindWords())
        assertEquals("Hears from the others", LogLine("heard", 0L, "x").kindWords())
        assertEquals("a long line stays closed", false, LogLine("says", 0L, "y".repeat(300)).openByDefault)
        assertEquals("Thinks is closed at first", false, LogLine("thinks", 0L, "short").openByDefault)
        assertEquals("a short one opens", true, LogLine("says", 0L, "short").openByDefault)
    }

    @Test fun theTimesAreMilliseconds()
    {
        // started 1797756822719, ended 1797756822721: two milliseconds, so under a second, and never a second per ms.
        assertEquals("two milliseconds is under a second, and is not zero", 1L, log.minds[0].seconds(1797756822721L))
        // The top-level `ended` is what makes a mind open; the recorded answer has three of them.
        val open = DeepThinkLog.of(resource("deepthink-log.json").replace("\"ended\":1797756822721", "\"ended\":0")
                .replace("\"ended\":1797756822720", "\"ended\":0"))!!
        assertEquals("an open mind is measured up to now", 2L, open.minds[0].seconds(1797756824719L))
        assertEquals("a mind with no end is measured up to now", 2L, open.minds[2].seconds(1797756824719L))
        assertEquals("no start is a gap", null, LogMind(1, 0, "", "waiting", "", 0, 0, 0L, 0L, null, "", null, null, emptyList()).seconds(1797756822721L))
    }

    @Test fun aFailureSaysWhyAndNotThatItIsFine()
    {
        val failed = DeepThinkLog.of(resource("deepthink-log.json")
                .replaceFirst("\"sure\":80", "\"sure\":80,\"failed\":\"the engine refused\""))!!
        val m = failed.minds[0]
        assertEquals("the engine refused", m.failed)
        assertEquals(true, m.words().contains("failed: the engine refused"))
        assertEquals("absent means it did not fail", null, log.minds[0].failed)
    }

    @Test fun theNumbersAfterwards()
    {
        assertEquals("1 s · 6 tokens · 2 per mind", log.numbers())
        val open = DeepThinkLog.of(resource("deepthink-log.json").replace("\"ended\":1797756822721", "\"ended\":0"))!!
        assertEquals("time not measured · 6 tokens · 2 per mind", open.numbers())
    }

    @Test fun theLiveAnswerParsesToo()
    {
        val live = io.vogsphere.tetnic.wallet.deepthink.DeepThinkWire.parse(resource("deepthink-live.json"))
        assertEquals(8, live.seatsTotal)
        assertEquals(1, live.openings.size)
        assertEquals("dt-22", live.openings[0].id)
        assertEquals("mind 1 is the one that waits, and it is in live", 4, live.openings[0].minds.size)
    }

    @Test fun onlyTheDeepThinkingEventGivesAnId()
    {
        val stream = listOf(
                "data: {\"id\":\"chatcmpl-1\",\"choices\":[{\"delta\":{\"content\":\"hi\"}}]}",
                "event: tetnic.deep_thinking",
                "data: {\"id\":\"dt-22\"}",
                "data: {\"id\":\"chatcmpl-2\",\"choices\":[{\"delta\":{\"content\":\"there\"}}]}",
                "data: [DONE]")
        assertEquals("dt-22", deepThinkingEventId(stream))
        assertEquals("a chat id is not a session id", null, deepThinkingEventId(stream - "event: tetnic.deep_thinking"))
        assertEquals(null, deepThinkingEventId(emptyList()))
    }
}
