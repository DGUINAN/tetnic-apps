package io.vogsphere.tetnic.wallet.keys

import io.vogsphere.tetnic.wallet.wallet.WalletSend
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * chainIdOf (Claude, answer card d0efe87432aa, 2026-12-17): the two real values from his trial group — the
 * base58 the tetnic answers as "chain" and the hex the QR code puts into TetnicEntry.keychainRoot are the SAME
 * 32 bytes — plus the refusals (63 characters, blanks, a base58 of 31 bytes). The hex below is
 * "KD4Kcv8iRvrzyL966FWsPTwsuZFeaai1a5GKTiVWqcE" decoded; it is the first 32 bytes of every address on that chain.
 */
class WalletStoreTest {

    private val hex = "04aa1676c13991cabc0f24236547ad8e06f3957bdc9cb6f248b0dea7f18ca423"
    private val b58 = "KD4Kcv8iRvrzyL966FWsPTwsuZFeaai1a5GKTiVWqcE"

    @Test
    fun chainIdOfHex64() {
        val bytes = chainIdOf(hex)
        assertEquals(32, bytes.size)
        assertEquals(hex, bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) })
    }

    @Test
    fun chainIdOfB58PrefixMatchesHex() {
        assertArrayEquals(chainIdOf(hex), chainIdOf("b58:$b58"))
    }

    @Test
    fun chainIdOfPlainBase58MatchesHex() {
        assertArrayEquals(chainIdOf(hex), chainIdOf(b58))
    }

    @Test
    fun chainIdOfHex63Refused() {
        assertThrows(IllegalArgumentException::class.java) { chainIdOf(hex.substring(0, 63)) }
    }

    @Test
    fun chainIdOfBlankRefused() {
        assertThrows(IllegalArgumentException::class.java) { chainIdOf("") }
        assertThrows(IllegalArgumentException::class.java) { chainIdOf("   ") }
    }

    @Test
    fun chainIdOfBase58Of31BytesRefused() {
        val short = WalletSend.base58Encode(ByteArray(31) { it.toByte() })
        assertThrows(IllegalArgumentException::class.java) { chainIdOf(short) }
    }
}