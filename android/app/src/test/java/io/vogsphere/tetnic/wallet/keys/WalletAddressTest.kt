package io.vogsphere.tetnic.wallet.keys

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.security.MessageDigest

/**
 * The wallet address derivation must compose exactly as the tetnic does. These tests
 * recompute each piece independently (RIPEMD-160 via the verified [Ripemd160], SHA-256 via the JDK) and check the
 * derived address against them, so a wrong composition or a regression in the primitives fails here. The
 * byte-exact match against the chain's own output is pinned by the chain's golden vectors.
 */
class WalletAddressTest {

    private val nonce = "TET".toByteArray(Charsets.UTF_8)

    private fun sha256(vararg parts: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        for (p in parts) md.update(p)
        return md.digest()
    }

    private fun sha256d(vararg parts: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        for (p in parts) md.update(p)
        val first = md.digest()
        val md2 = MessageDigest.getInstance("SHA-256")
        md2.update(first)
        return md2.digest()
    }

    private fun concat(vararg parts: ByteArray): ByteArray {
        var total = 0
        for (p in parts) total += p.size
        val out = ByteArray(total)
        var off = 0
        for (p in parts) { System.arraycopy(p, 0, out, off, p.size); off += p.size }
        return out
    }

    private fun deriveIndependent(chainId: ByteArray, keyMaterial: ByteArray): ByteArray {
        val hash = Ripemd160.getHash(sha256(keyMaterial, nonce, chainId))
        val extended = concat(chainId, hash)
        val chk4 = sha256d(extended, nonce).copyOfRange(0, 4)
        return concat(extended, chk4)
    }

    @Test fun matchesIndependentDerivation() {
        val chainId = ByteArray(32) { (it * 31 + 7).toByte() }
        val pk = "the-holder's-falcon-public-key-material".toByteArray(Charsets.UTF_8)
        assertArrayEquals(deriveIndependent(chainId, pk), WalletAddress.derive(chainId, pk))
    }

    @Test fun addressIs56BytesAndChainIdIsPrefix() {
        val chainId = ByteArray(32) { it.toByte() }
        val addr = WalletAddress.derive(chainId, "pk".toByteArray())
        assertEquals(WalletAddress.ADDRESS_BYTES, addr.size)
        assertArrayEquals(chainId, addr.copyOfRange(0, WalletAddress.CHAIN_ID_BYTES))
        assertArrayEquals(chainId, WalletAddress.chainIdOf(addr))
    }

    @Test fun deterministic() {
        val chainId = ByteArray(32) { (it * 13).toByte() }
        val pk = "same-key".toByteArray()
        assertArrayEquals(WalletAddress.derive(chainId, pk), WalletAddress.derive(chainId, pk))
    }

    @Test fun differentKeyDifferentAddress() {
        val chainId = ByteArray(32) { it.toByte() }
        val a = WalletAddress.derive(chainId, "key-a".toByteArray())
        val b = WalletAddress.derive(chainId, "key-b".toByteArray())
        for (i in 0 until a.size) if (a[i] != b[i]) return  // differs somewhere in the key-hash or checksum
        fail("two different keys produced the same address")
    }

    @Test fun checksumValidatesOwnBytes() {
        val chainId = ByteArray(32) { (it * 5 + 1).toByte() }
        val addr = WalletAddress.derive(chainId, "pk".toByteArray())
        // The chain's parse side re-derives the checksum from the first 52 bytes; ours must agree.
        assertArrayEquals(WalletAddress.checksumOf(addr), addr.copyOfRange(52, 56))
        assertArrayEquals(sha256d(addr.copyOfRange(0, 52), nonce).copyOfRange(0, 4), addr.copyOfRange(52, 56))
    }

    @Test fun wrongChainIdLengthRefused() {
        try { WalletAddress.derive(ByteArray(31), "pk".toByteArray()); fail("short chain id accepted") }
        catch (e: IllegalArgumentException) { /* refused */ }
    }

    @Test fun emptyKeyMaterialRefused() {
        try { WalletAddress.derive(ByteArray(32), ByteArray(0)); fail("empty key material accepted") }
        catch (e: IllegalArgumentException) { /* refused */ }
    }
}