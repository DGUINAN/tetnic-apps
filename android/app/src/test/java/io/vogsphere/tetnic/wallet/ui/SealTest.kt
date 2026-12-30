package io.vogsphere.tetnic.wallet.ui

import io.vogsphere.tetnic.wallet.ui.components.MerkleView
import io.vogsphere.tetnic.wallet.ui.components.Seal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SealTest {
    @Test fun theSentenceNeverCallsAWrongOrThinSignatureTheGroupsWord() {
        assertEquals("signed by 4 of 6, 4 needed: checked, this is the group's word", Seal(listOf(0, 1, 2, 5), 6, 4, true).says())
        assertEquals("signed by 3 of 6, 4 needed: checked, but not enough members signed", Seal(listOf(0, 1, 2), 6, 4, true).says())
        assertTrue(Seal(listOf(0, 1, 2, 3), 6, 4, false).says().endsWith("WRONG"))
        assertTrue(Seal(listOf(0, 1, 2, 3), 6, 4, null).says().endsWith("not checked here"))
        assertFalse("the same member twice counts once", Seal(listOf(1, 1, 1, 1), 6, 4, true).enough)
        assertFalse("nothing needed is never enough", Seal(listOf(0), 1, 0, true).enough)
    }

    @Test fun theWayGoesFromTheLeafToTheRoot() {
        assertEquals(listOf(3 to 5, 2 to 2, 1 to 1, 0 to 0), MerkleView.way(3 to 5))
        assertEquals(listOf(0 to 0), MerkleView.way(0 to 0))
    }
}
