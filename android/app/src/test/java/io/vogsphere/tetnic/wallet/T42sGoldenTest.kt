package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.keys.WalletAddress
import io.vogsphere.tetnic.wallet.wallet.T42s
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

/**
 * The phone's T42s encoder must reproduce, byte for byte, what the real tetnic client builds. The golden vectors are
 * main's own output (android/tools/golden-vectors GoldenT42s run against the tetnic, PQC era: Falcon-512 +
 * ML-KEM-1024). Pure JVM: no crypto library needed. The vector's "signature" field is only the envelope's toString,
 * so the test reads the signature envelope back off the signed body, checks its structure, then re-emits it. Any
 * difference from the golden is a format change.
 */
class T42sGoldenTest {
    private val golden = JSONObject(javaClass.getResource("/golden/t42s-golden.json")!!.readText())

    /** Typed strings from the tetnic encoders: "b64:..", "b58:..". */
    private fun bytes(s: String): ByteArray {
        val body = s.substringAfterLast(':')
        return when {
            s.contains("b64:") -> Base64.getDecoder().decode(body)
            s.contains("b58:") -> base58(body)
            else -> error("unknown encoding: $s")
        }
    }

    @Test fun everyVectorIsByteIdentical() {
        val key = bytes(golden.getString("user_key"))
        val vectors = golden.getJSONArray("vectors")
        assertEquals(4, vectors.length())
        for (i in 0 until vectors.length()) {
            val v = vectors.getJSONObject(i)
            val to = bytes(v.getString("to"))
            val unsigned = T42s.unsignedWire(key, v.getLong("sends"), listOf(T42s.Transfer(to, v.getLong("amount"))))
            assertArrayEquals("unsigned_wire #$i", bytes(v.getString("unsigned_wire")), unsigned)

            // The signature envelope is the trailing bin(...) of the signed body; read it back, check it, re-emit.
            val signedBody = bytes(v.getString("signed_body"))
            val sig = signatureEnvelope(signedBody, unsigned)
            checkSigEnvelope(sig, v.getString("signature"))
            assertArrayEquals("signed_body #$i", signedBody, T42s.signedBody(unsigned, sig))
            val full = T42s.signedWithHeader(unsigned, sig)
            assertArrayEquals("signed_with_header #$i", bytes(v.getString("signed_with_header")), full)
            assertArrayEquals("tx_id #$i", bytes(v.getString("tx_id_sha256")), T42s.txId(full))
        }
    }

    /** The 'K' public-key-set envelope layout, measured against the chain's PQPublicKey encoding. */
    @Test fun userKeyEnvelopeStructure() {
        val key = bytes(golden.getString("user_key"))
        assertEquals(T42s.USER_KEY_TAG.toByte(), key[0])                       // 'K'
        assertEquals(0x01.toByte(), key[1])                                    // format version 1
        assertEquals(1, u16(key, 2))                                           // one entry
        assertEquals(0x11, key[4].toInt() and 0xFF)                            // Falcon-512 scheme id
        val pkLen = u16(key, 5)
        assertEquals(897, pkLen)                                               // Falcon-512 public key
        assertEquals(0x55, key[7 + pkLen].toInt() and 0xFF)                    // ML-KEM-1024 kem id
        assertEquals(1568, u16(key, 8 + pkLen))                                // ML-KEM-1024 public key
        assertEquals(2475, key.size)
    }

    /** The wallet address is the hash of the WHOLE 'K' envelope (not the raw pk) — pinned against main's output. */
    @Test fun addressIsTheEnvelopeHash() {
        val self = bytes(golden.getString("self_address"))
        val key = bytes(golden.getString("user_key"))
        assertArrayEquals(self, WalletAddress.derive(T42s.chainIdOf(self), key))
    }

    @Test fun addressNamesTheFixtureChain() {
        val self = bytes(golden.getString("self_address"))
        assertEquals(56, self.size)
        // first 32 bytes = SHA-256(wire(fixture keychain generation 0)), the founding chain id
        assertArrayEquals(Base64.getDecoder().decode("5Rzsuu+35Q1IwDMOV+uBsr5NRhGN5IOHwnFhQumhBk4="), T42s.chainIdOf(self))
    }

    @Test fun vlongBoundaries() {
        assertArrayEquals(byteArrayOf(0x7f), T42s.vlong(127))
        assertArrayEquals(byteArrayOf(0x80.toByte(), 0x80.toByte()), T42s.vlong(128))
        assertArrayEquals(byteArrayOf(0xC0.toByte(), 0, 0x40, 0), T42s.vlong(1L shl 14))
        assertArrayEquals(byteArrayOf(0xE0.toByte(), 0, 0, 0, 0x20, 0, 0, 0), T42s.vlong(1L shl 29))
    }

    @Test(expected = IllegalArgumentException::class) fun refusesZeroAmount() { T42s.Transfer(ByteArray(56), 0) }
    @Test(expected = IllegalArgumentException::class) fun refusesShortAddress() { T42s.Transfer(ByteArray(24), 1) }
    @Test(expected = IllegalArgumentException::class) fun refusesNegativeVlong() { T42s.vlong(-1) }
    @Test(expected = IllegalArgumentException::class) fun refusesRawKeyNotEnvelope() {
        T42s.unsignedWire(ByteArray(96), 0, listOf(T42s.Transfer(ByteArray(56), 1)))
    }
    @Test(expected = IllegalArgumentException::class) fun refusesRawSigNotEnvelope() {
        T42s.signedBody(ByteArray(10), ByteArray(48))
    }

    // ---- helpers ----

    /** Read the trailing bin(signature envelope) off a signed body: prefix ‖ unsignedWire ‖ 01 ‖ bin(sig). */
    private fun signatureEnvelope(signedBody: ByteArray, unsignedWire: ByteArray): ByteArray {
        val prefixLen = 1 + 9 + 5 // PRESENT + DOMAIN_TET + utf("T42s")
        val off = prefixLen + unsignedWire.size
        require(off < signedBody.size && signedBody[off] == 0x01.toByte()) { "signature presence indicator missing" }
        val (sigLen, vlen) = readVlong(signedBody, off + 1)
        val start = off + 1 + vlen
        require(start + sigLen == signedBody.size.toLong()) { "signature envelope does not run to the end of the body" }
        return signedBody.copyOfRange(start, (start + sigLen).toInt())
    }

    /** Check the 'S' signature-set envelope against the vector's toString (key id) + scheme + declared length. */
    private fun checkSigEnvelope(sig: ByteArray, toStringField: String) {
        require(sig.size >= 23) { "signature envelope too short: ${sig.size}" }
        assertEquals(T42s.SIGNATURE_TAG.toByte(), sig[0])                      // 'S'
        assertEquals(0x01.toByte(), sig[1])                                    // format version 1
        assertEquals(1, u16(sig, 2))                                           // one signature
        val keyId = sig.copyOfRange(4, 20)
        assertEquals(0x11, sig[20].toInt() and 0xFF)                           // Falcon-512 scheme id
        assertEquals(sig.size - 23, u16(sig, 21))                              // declared raw-signature length
        val expectedHex = toStringField.substringAfter('{').substringBefore('}')
        val actualHex = keyId.take(6).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        assertEquals("key id shown in toString", expectedHex, actualHex)
    }

    /** Unsigned variable-length integer at [off]; returns (value, bytes consumed). */
    private fun readVlong(b: ByteArray, off: Int): Pair<Long, Int> {
        val first = b[off].toInt() and 0xFF
        return when {
            first < 0x80 -> first.toLong() to 1
            first < 0xC0 -> (((first and 0x7F).toLong() shl 8) or (b[off + 1].toLong() and 0xFF)) to 2
            first < 0xE0 -> (beLong(b, off, 4) and 0x3FFFFFFF) to 4
            else -> (beLong(b, off, 8) and 0x0FFFFFFF) to 8
        }
    }

    private fun beLong(b: ByteArray, off: Int, len: Int): Long {
        var v = 0L
        for (i in 0 until len) v = (v shl 8) or (b[off + i].toLong() and 0xFF)
        return v
    }

    private fun u16(b: ByteArray, off: Int): Int = ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    private fun base58(s: String): ByteArray {
        val alphabet = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
        var n = java.math.BigInteger.ZERO
        for (c in s) n = n.multiply(java.math.BigInteger.valueOf(58)).add(java.math.BigInteger.valueOf(alphabet.indexOf(c).toLong().also { require(it >= 0) }))
        val raw = n.toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
        val zeros = s.takeWhile { it == '1' }.length
        return ByteArray(zeros) + raw
    }
}