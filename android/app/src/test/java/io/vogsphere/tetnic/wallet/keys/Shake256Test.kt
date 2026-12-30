package io.vogsphere.tetnic.wallet.keys

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * SHAKE256 pinned against reference vectors. The ground truth is Python's hashlib.shake_256 (FIPS 202 SHAKE); these
 * exact byte strings were generated with it and must never change — if one goes red the sponge is wrong and no
 * wallet seed derived from it is trustworthy. The seed-shaped vector is the exact input the wallet derivation uses
 * (domain || 32 entropy bytes 0x00..0x1f || wallet number 0 as 4 big-endian bytes), squeezed to 64 bytes.
 */
class Shake256Test {

    private fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    @Test fun emptyInput() {
        assertEquals(
            "46b9dd2b0ba88d13233b3feb743eeb243fcd52ea62b81b82b50c27646ed5762f",
            hex(Shake256.hash(ByteArray(0), 32)),
        )
    }

    @Test fun abcInput() {
        assertEquals(
            "483366601360a8771c6863080cc4114d8db44530f8f1e1ee4f94ea37e78b5739",
            hex(Shake256.hash("abc".toByteArray(), 32)),
        )
    }

    @Test fun domainString() {
        assertEquals(
            "fbf6213f67f824ab3edf48f3edf513a080cb8a89562af8ce801981a42bd4aa84",
            hex(Shake256.hash(WalletSeed.DOMAIN.toByteArray(), 32)),
        )
    }

    @Test fun seedShapedWalletDerivation() {
        val input = WalletSeed.DOMAIN.toByteArray() +
            ByteArray(32) { it.toByte() } +
            byteArrayOf(0, 0, 0, 0)
        assertEquals(
            "b9c3912d4b95e19c31fd1c2a472f39b3ec2d483652fbcdf291a15077b1e8cfad" +
                "0b78708d0a4adc4a95634c92bc56f2742b5461d7b9a395b879fddfbfe054f72f",
            hex(Shake256.hash(input, 64)),
        )
    }

    @Test fun squeezeCrossesTheRateBoundary() {
        // 1000 bytes spans the 136-byte rate many times; the first 32 bytes must still equal shake256("abc") 32B.
        val long = Shake256.hash("abc".toByteArray(), 1000)
        assertEquals(1000, long.size)
        assertArrayEquals(Shake256.hash("abc".toByteArray(), 32), long.copyOfRange(0, 32))
    }

    @Test fun incrementalAbsorbEqualsOneShot() {
        val data = "the quick brown fox jumps over the lazy dog".toByteArray()
        val oneShot = Shake256.hash(data, 48)
        val streamed = Shake256()
        streamed.update(data.copyOfRange(0, 10))
        streamed.update(data.copyOfRange(10, 30))
        streamed.update(data.copyOfRange(30, data.size))
        assertArrayEquals(oneShot, streamed.dofinal(48))
    }
}