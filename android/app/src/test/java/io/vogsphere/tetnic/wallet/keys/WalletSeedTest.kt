package io.vogsphere.tetnic.wallet.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wallet seed derivation: SHAKE256("TETNIC-WALLET-KEY-v1" || entropy || walletNumber-BE). Checked that the
 * domain is the named-for-ever v1 string, that the same entropy at the same wallet number is stable, that different
 * wallet numbers give different seeds from one word set, and that a wrong entropy length is rejected.
 */
class WalletSeedTest {

    private fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    @Test fun domainIsNamedForEver() {
        assertEquals("TETNIC-WALLET-KEY-v1", WalletSeed.DOMAIN)
    }

    @Test fun derivationIsStable() {
        val entropy = ByteArray(32) { (it * 7).toByte() }
        val a = WalletSeed.derive(entropy, 0)
        val b = WalletSeed.derive(entropy, 0)
        assertEquals(hex(a), hex(b))
        assertEquals(WalletSeed.DEFAULT_SEED_BYTES, a.size)
    }

    @Test fun walletNumberSelectsTheWallet() {
        val entropy = ByteArray(32) { (it * 7).toByte() }
        val s0 = WalletSeed.derive(entropy, 0)
        val s1 = WalletSeed.derive(entropy, 1)
        val s999 = WalletSeed.derive(entropy, 999)
        assertFalse(hex(s0), hex(s0) == hex(s1))
        assertFalse(hex(s0), hex(s0) == hex(s999))
        assertFalse(hex(s1), hex(s1) == hex(s999))
    }

    @Test fun matchesTheSeedShapedReferenceVector() {
        // entropy 0x00..0x1f at wallet 0, 64 bytes: the exact input pinned in Shake256Test.
        val entropy = ByteArray(32) { it.toByte() }
        assertEquals(
            "b9c3912d4b95e19c31fd1c2a472f39b3ec2d483652fbcdf291a15077b1e8cfad" +
                "0b78708d0a4adc4a95634c92bc56f2742b5461d7b9a395b879fddfbfe054f72f",
            hex(WalletSeed.derive(entropy, 0, 64)),
        )
    }

    @Test fun rejectsWrongEntropyLength() {
        assertThrows(IllegalArgumentException::class.java) { WalletSeed.derive(ByteArray(31), 0) }
        assertThrows(IllegalArgumentException::class.java) { WalletSeed.derive(ByteArray(0), 0) }
    }

    @Test fun rejectsNegativeWalletNumber() {
        assertThrows(IllegalArgumentException::class.java) { WalletSeed.derive(ByteArray(32), -1) }
    }

    @Test fun seedBytesIsHonoured() {
        val entropy = ByteArray(32)
        assertEquals(32, WalletSeed.derive(entropy, 0, 32).size)
        assertEquals(128, WalletSeed.derive(entropy, 0, 128).size)
    }
}