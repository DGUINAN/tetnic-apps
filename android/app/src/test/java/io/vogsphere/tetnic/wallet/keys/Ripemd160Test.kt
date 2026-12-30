package io.vogsphere.tetnic.wallet.keys

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The phone's RIPEMD-160 must produce the same bytes as the chain's (io.vogsphere.util.Ripemd160),
 * because the wallet address derivation hashes with it. These expected values were captured by running
 * the chain's Java implementation on the same inputs (and RIPEMD160("") is the published standard
 * vector), so a divergence between the phone and the chain fails here, not on a live chain.
 */
class Ripemd160Test {

    private fun hex(b: ByteArray): String {
        val sb = StringBuilder()
        for (x in b) sb.append(String.format("%02x", x))
        return sb.toString()
    }

    private fun check(input: String, expected: String) {
        assertEquals(expected, hex(Ripemd160.getHash(input.toByteArray(Charsets.UTF_8))))
    }

    @Test fun emptyString() = check("", "9c1185a5c5e9fc54612808977ee8f548b2258d31")

    @Test fun abc() = check("abc", "8eb208f7e05d987a9b044a8e98c6b087f15a0bfc")

    @Test fun message() = check("message", "1dddbe1bea18cfda41f3fa4e6e66dbbbab93774e")

    @Test fun fox() = check("The quick brown fox jumps over the lazy dog", "37f332f68db77bd9d7edd4969571ad671cf9dd3b")

    @Test fun tetDomain() = check("TET", "8361650007f386da4342fbf0cdf0608cd9cacaa5")

    /** The "TET" string is hashed inside the address derivation; pin it so the derivation's inner hash is fixed. */
    @Test fun addressInnerHashIsStable() {
        // SHA-256(pk ‖ "TET" ‖ chainId) then RIPEMD160 — the inner SHA-256 is the phone's MessageDigest; here we
        // only pin RIPEMD160 of a fixed 32-byte-ish input to catch any regression in the port.
        val input = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        check(input, "6de80618aee1dfe6ab7c7df308aa2d4e9cbe3e46")
    }

    @Test fun blockSizeBoundary() {
        // 64 bytes = exactly one block: exercises the padding path that a shorter message does not.
        val b = ByteArray(64) { i -> i.toByte() }
        assertEquals("2581f5e9f957b44b0fa24d31996de47409dd1e0f", hex(Ripemd160.getHash(b)))
    }

    @Test fun outputIs20Bytes() {
        assertEquals(20, Ripemd160.getHash(ByteArray(0)).size)
        assertEquals(20, Ripemd160.getHash(ByteArray(200)).size)
    }
}