package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The doorman's `asleep`, read as it is: a field that is not there is a gap, not a state. */
class EngineInfoTest
{
    @Test fun theFieldAsTheDoormanAnswersIt()
    {
        val asleep = EngineInfo.of("""{"object":"list","data":[{"id":"lfm3-1.7b","asleep":true}]}""")
        assertEquals("lfm3-1.7b · asleep", asleep.words())
        val awake = EngineInfo.of("""{"object":"list","data":[{"id":"lfm3-1.7b","asleep":false}]}""")
        assertEquals("lfm3-1.7b · running", awake.words())
    }

    @Test fun aTetnicThatDoesNotSayIsSaidAsGapNotAsAsleep()
    {
        // Measured on a member today: /v1/models has no `asleep` field at all.
        // Claude, 2026-12-20: a model in the list with no doorman fields is AWAKE — no doorman means it never sleeps.
        val quiet = EngineInfo.of("""{"object":"list","data":[{"id":"garkbit","object":"model","owned_by":"tetnic"}]}""")
        assertEquals(true, quiet.awake)
        assertEquals("garkbit · running", quiet.words())
        // The gap is a tetnic that answers nothing, or lists nothing.
        assertEquals(null, EngineInfo.of("""{"data":[]}""").awake)
        assertEquals(null, EngineInfo.of("not json").awake)
    }

    @Test fun anEmptyListIsNoModelNotAZero()
    {
        val empty = EngineInfo.of("""{"object":"list","data":[]}""")
        assertEquals(null, empty.awake)
        assertEquals("no model named", empty.words())
        val broken = EngineInfo.of("not json")
        assertEquals("no model named", broken.words())
    }

    // ── The doorman's fields as the Java carries them (the tetnic) ─────
    @Test fun wakingAndTheTimeAStartTook()
    {
        val waking = EngineInfo.of("""{"data":[{"id":"lfm3-1.7b","asleep":true,"waking":true,"wake_seconds":41}]}""")
        assertEquals("lfm3-1.7b · waking (the last start took 41 s)", waking.words())
        val asleep = EngineInfo.of("""{"data":[{"id":"lfm3-1.7b","asleep":true,"waking":false,"wake_seconds":41}]}""")
        assertEquals("lfm3-1.7b · asleep · starts in 41 s", asleep.words())
        assertTrue("the answer carries the doorman's fields", waking.doorman)
    }

    @Test fun anEngineWithoutADoormanRunsAndSaysNoMore()
    {
        // Claude, 2026-12-20: an engine with no doorman never sleeps, so its card says running, not "does not say".
        val plain = EngineInfo.of("""{"data":[{"id":"garkbit","asleep":false}]}""")
        assertEquals("garkbit · running", plain.words())
        val noFields = EngineInfo.of("""{"data":[{"id":"garkbit"}]}""")
        assertEquals("no doorman at all: running, not a gap", true, noFields.awake)
    }
}
