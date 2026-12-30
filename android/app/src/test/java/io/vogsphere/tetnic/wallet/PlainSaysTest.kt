package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.wallet.AdminClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** A refusal reaches the screen as one plain sentence: never a stack trace, never a class name. */
class PlainSaysTest {
    private val seen = "Wallet doesn't exist  : \"b58:6iQbCRup39njkSSJwcKfNQBkbLH9VY21\" : Transfer : \n" +
        "  at io.example.Transfer.validateArtifact(Transfer.java:213)\n" +
        "  at io.example.Dispatcher.validateArtifact(Dispatcher.java:57)"

    @Test fun theWalletCaseFromAPhoneReadsAsWords() {
        val s = AdminClient.Refused(422, seen).says!!
        assertFalse(s, s.contains(" at io.") || s.contains("Transfer") || s.contains("b58:"))
        assertEquals("This wallet has no coins on this group yet. Pay from a wallet of this group that holds coins, or receive coins into this one first.", s)
    }

    @Test fun aStackFrameOnTheSameLineIsCut() =
        assertEquals("the lock is spent", AdminClient.plainSays("the lock is spent at io.example.Y.z(Y.java:1)"))

    @Test fun aTrailingClassNameIsCut() =
        assertEquals("exchange refund: lock Ld was already refunded", AdminClient.plainSays("exchange refund: lock Ld was already refunded : ExchangeTxn :"))

    @Test fun anOrdinarySentenceStaysAsItIs() =
        assertEquals("This access key may not do that.", AdminClient.plainSays("This access key may not do that."))

    @Test fun nothingStaysNothing() {
        assertEquals(null, AdminClient.plainSays(null))
        assertEquals("", AdminClient.plainSays(""))
    }
}
