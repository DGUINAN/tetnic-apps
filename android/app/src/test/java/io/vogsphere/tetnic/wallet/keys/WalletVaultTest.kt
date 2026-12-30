package io.vogsphere.tetnic.wallet.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The vault state machine: create shows a fresh 24-word set, confirm requires the user to retype it
 * exactly, and restore turns typed words back into the same seed the create used. These tests run the pure logic
 * only — they never touch a Keystore and never derive a key.
 */
class WalletVaultTest {

    @Test fun vaultIsOnInEveryBuild() {
        assertTrue("a phone wallet works in every build since 2026-12-21", WalletVault.isEnabled)
    }

    @Test fun createGivesTwentyFourValidWords() {
        val created = WalletVault.create()
        assertEquals(RecoveryWords.WORD_COUNT, created.words.size)
        // the words must decode back to the created entropy (checksum intact)
        assertTrue(RecoveryWords.decode(created.words).contentEquals(created.ref.entropy))
        assertEquals(0, created.ref.walletNumber)
    }

    @Test fun createIsRandomEachTime() {
        val a = WalletVault.create()
        val b = WalletVault.create()
        assertFalse(a.words.joinToString(" ") == b.words.joinToString(" "))
    }

    @Test fun confirmAcceptsTheExactWords() {
        val created = WalletVault.create()
        val ref = WalletVault.confirm(created, created.words)
        assertEquals(created.ref, ref)
    }

    @Test fun confirmRejectsDifferentWords() {
        val created = WalletVault.create()
        val other = WalletVault.create()
        assertThrows(IllegalArgumentException::class.java) { WalletVault.confirm(created, other.words) }
    }

    @Test fun confirmRejectsAMistypedWord() {
        val created = WalletVault.create()
        val bad = created.words.toMutableList().also { it[3] = "notaword" }
        assertThrows(IllegalArgumentException::class.java) { WalletVault.confirm(created, bad) }
    }

    @Test fun restoreGivesTheSameSeedAsCreate() {
        val created = WalletVault.create()
        val viaRestore = WalletVault.restore(created.words, 0)
        val viaVault = WalletVault.seedFor(created.ref)
        assertTrue(viaRestore.contentEquals(viaVault))
        assertEquals(WalletSeed.DEFAULT_SEED_BYTES, viaRestore.size)
    }

    @Test fun restoreOfTheSameWordsAtDifferentNumbersDiffers() {
        val created = WalletVault.create()
        val s0 = WalletVault.restore(created.words, 0)
        val s1 = WalletVault.restore(created.words, 1)
        assertFalse(s0.contentEquals(s1))
    }

    @Test fun restoreRejectsBadWords() {
        val bad = (0 until 24).map { "notaword" }
        assertThrows(IllegalArgumentException::class.java) { WalletVault.restore(bad) }
    }
}