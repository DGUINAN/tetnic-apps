package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.ui.screens.homeTourSays
import io.vogsphere.tetnic.wallet.wallet.KeptBy
import io.vogsphere.tetnic.wallet.wallet.Purse
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tour asks ONE tetnic, and Jag keeps what he is told. Two groups on one phone, the tour of the first asked
 * of the first: nothing of the second may be in what goes out, and the titles of the person's chats are never
 * sent at all. Written after Claude's review of 2026-12-20, which found the page sending the whole screen —
 * "So group A's Jag is told what the person owns in group B".
 */
class HomeTourPrivacyTest {
    private val a = Purse(KeptBy.Phone, "a1".repeat(16), "Bread of A", "tetnic-a", 5_000_000_000L, 0)
    private val b = Purse(KeptBy.Phone, "b2".repeat(16), "Coins of B", "tetnic-b", 7_000_000_000L, 0)

    @Test fun askedAboutA_saysNothingOfB() {
        val says = homeTourSays("tetnic-a", listOf(a, b), emptyList<Any>())
        val all = says.values.joinToString(" | ")
        assertTrue("A's own wallet is told: $all", all.contains("Bread of A"))
        assertFalse("B's name is not: $all", all.contains("Coins of B"))
        assertFalse("B's amount is not: $all", all.contains("7000"))
    }

    @Test fun theChatsOfThisPhoneAreNeverSent() {
        val says = homeTourSays("tetnic-a", listOf(a), listOf(Any(), Any()))
        assertFalse("no chat value, ever", says.containsKey("chats"))
        assertTrue("the agents of the asked tetnic are told: ${says["agents"]}", says["agents"]!!.contains("2 agents"))
    }

    @Test fun askedAboutNothing_sendsNoWalletValues() {
        val says = homeTourSays(null, listOf(a, b), null)
        assertFalse("with no tetnic asked, no wallet is named", says.containsKey("wallets"))
    }
}
