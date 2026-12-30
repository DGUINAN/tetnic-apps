package io.vogsphere.tetnic.wallet.research

import org.junit.Assert.assertEquals
import org.junit.Test

/** The knobs come from the tetnic. A limit it did not answer is a gap, never an invented default. */
class ResearchRulesTest
{
    @Test fun theRangesComeFromTheAnswer()
    {
        // The server's shape, from Claude 2026-12-20: now.* is where the knobs start, limits.* is the largest,
        // and the smallest is always 1.
        val r = DeepThinkRules.of("""{"now":{"always":false,"minds":3,"depth":1,"minutes":30,"parts":["a"],"rules":"r","closing":"c"},
            "original":{"minds":3,"depth":1,"minutes":30},"limits":{"minds":32,"depth":6,"minutes":240},"always_for_this_key":true}""")
        assertEquals(1..32, r.minds)
        assertEquals(1..6, r.depth)
        assertEquals(1..240, r.minutes)
        assertEquals(true, r.alwaysForThisKey)
        assertEquals("Minds: 1 to 32 · Forks of forks: 1 to 6 · Minutes: 1 to 240", r.words())
        assertEquals(3, (r.now["minds"] as Int))
    }

    @Test fun aTetnicThatSaysNothingSaysNothing()
    {
        val r = DeepThinkRules.of("{}")
        assertEquals(null, r.minds)
        assertEquals(null, r.alwaysForThisKey)
        assertEquals("Minds: the tetnic does not say · Forks of forks: the tetnic does not say · Minutes: the tetnic does not say", r.words())
        assertEquals("not json is the same gap", "Minds: the tetnic does not say · Forks of forks: the tetnic does not say · Minutes: the tetnic does not say", DeepThinkRules.of("not json").words())
    }

    @Test fun theChatFieldIsTheKnobsOrFalse()
    {
        assertEquals("false", deepThinkingField(on = false, minds = 4, depth = 1, minutes = 10))
        val body = deepThinkingField(on = true, minds = 4, depth = 1, minutes = 10)
        assertEquals(true, body.contains("\"minds\":4") && body.contains("\"depth\":1") && body.contains("\"minutes\":10"))
        assertEquals("a knob nobody set is absent, not zero", "{}", deepThinkingField(on = true, null, null, null))
    }
}
