package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.ui.Dest
import io.vogsphere.tetnic.wallet.ui.jagPageKey
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The card on a page asks Jag with a page key; the member answers from the memory pack, whose leaves are tagged
 * with that key. Two names for one page means Jag is asked a question nobody has an answer to, and he answers
 * without the texts — silently, with a plausible sentence. This is the pairing test for that.
 *
 * It reads the app's own `assets/tour.json`, the file the pack's leaves are generated from
 * (made by one script), so the app, the pack and the card are checked against one source.
 */
class JagPageKeyMatchesTourPagesTest
{
    private fun tourPages(): Set<String>
    {
        val f = File("src/main/assets/tour.json")
        assertTrue("no tour.json at ${f.absolutePath}", f.isFile)
        val pages = JSONObject(f.readText()).getJSONObject("pages")
        return pages.keys().asSequence().toSet()
    }

    @Test fun telemetryIsAskedWithTheKeyThePackCarries()
    {
        assertEquals("app/admin/telemetry", jagPageKey(Dest.Telemetry))
        assertTrue("the pack's telemetry leaves are tagged app/admin/telemetry, and tour.json must agree",
                tourPages().contains("app/admin/telemetry"))
    }

    /** Every destination's card key must be a page the tours define, or the card asks into empty air. */
    @Test fun everyDestinationHasATourPage()
    {
        val pages = tourPages()
        val missing = Dest.values().map { it to jagPageKey(it) }.filter { !pages.contains(it.second) }
        assertEquals("destinations whose Jag key has no tour page: " +
                missing.joinToString(", ") { "${it.first} -> ${it.second}" }, 0, missing.size)
    }
}
