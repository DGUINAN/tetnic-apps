package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.research.ResearchWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The deep-thinking knobs (app 31, Claude's point 1): on a wide screen the knobs card is the narrow column of the
 * split, and "Minutes" broke in the middle of the word. The words of a knob go ABOVE its buttons, at every width.
 */
class DeepThinkKnobsTest {

    @Test fun theWideSplitGivesTheAskingTheRoom() {
        val (ask, knobs) = deepSplitWide()
        assertTrue("asking is the wider column", ask > knobs)
        // At 721 dp the knobs card is about a third of the page: the room a knob's sentence needs.
        val card = (721f - 12f) * knobs / (ask + knobs)
        assertTrue("the card is too narrow for words beside buttons: $card dp", card < 300f)
    }

    @Test fun theKnobsAreTheThreeTheServerNames() {
        // Names come from the server's fields, not from my guess: minds, depth, minutes.
        assertEquals(listOf("Minds", "Forks of forks", "Minutes"),
            listOf(ResearchWords.KNOB_MINDS, ResearchWords.KNOB_FORKS, ResearchWords.KNOB_MINUTES))
    }
}
