package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Golden vector test: verifies that the phone's Falcon-512 signing is byte-identical with vog-pqc on the JVM.
 *
 * The vectors are generated from vog-pqc on the JVM (see docs/pq-vectors.json). The test loads the
 * test secret key, signs the test message with the pre-computed seed, and verifies the signature matches.
 *
 * The test is skipped if libtetnicpqc.so is not available (JVM without the native library).
 */
class PqSigningTest {

    private fun loadVectors(): JSONObject {
        val file = File("../../docs/pq-vectors.json")
        assertTrue("pq-vectors.json not found at ${file.absolutePath}", file.exists())
        return JSONObject(file.readText())
    }

    @Test
    fun goldenVectorSignVerify() {
        assumeTrue(File((System.getenv("TETNIC_LIB") ?: "/nonexistent") + "/libtetnicpqc.so").exists())
        val v = loadVectors()
        val msg = PqSigning.unhex(v.getString("message_hex"))
        val sk = PqSigning.unhex(v.getString("raw_sk_hex"))
        val pk = PqSigning.unhex(v.getString("raw_pk_hex"))
        val seed = PqSigning.unhex(v.getString("seed_hex"))
        val expectedSig = PqSigning.unhex(v.getString("encoded_sig_hex"))

        // Sign with the pre-computed seed
        val sig = PqSigning.sign("Falcon-512", sk, msg, seed)

        // The encoded signature is 'S' | version 1 | u16 count | count x (keyId[16] | scheme | u16 len | sig)
        // Parse the encoded signature to extract the raw Falcon signature
        val rawExpected = parseRawSignature(expectedSig)

        // The raw Falcon signature must be byte-identical with vog-pqc
        assertEquals("signature must be byte-identical with vog-pqc",
            PqSigning.hex(rawExpected), PqSigning.hex(sig))

        // Verify with the public key
        assertTrue("signature must verify with the public key",
            PqSigning.verify("Falcon-512", pk, msg, sig))
    }

    @Test
    fun goldenVectorSeedDerivation() {
        assumeTrue(File((System.getenv("TETNIC_LIB") ?: "/nonexistent") + "/libtetnicpqc.so").exists())
        val v = loadVectors()
        val msg = PqSigning.unhex(v.getString("message_hex"))
        val seed = PqSigning.unhex(v.getString("seed_hex"))

        // The seed is deterministic: SHA-512(DET_DOMAIN || encoded_secret_key || message)
        // We don't have the encoded secret key here, so we just verify the seed length
        assertEquals("seed must be 64 bytes (SHA-512)", 64, seed.size)
    }

    @Test
    fun hexRoundTrip() {
        val bytes = byteArrayOf(0x00, 0x01, 0x0a, 0x0f, 0x10, 0xff.toByte())
        val hex = PqSigning.hex(bytes)
        assertEquals("00010a0f10ff", hex)
        val decoded = PqSigning.unhex(hex)
        assertArrayEquals(bytes, decoded)
    }

    @Test
    fun unhexRejectsInvalidChar() {
        try {
            PqSigning.unhex("zz")
            fail("should throw on invalid hex char")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    private fun parseRawSignature(encoded: ByteArray): ByteArray {
        var pos = 0
        pos++  // tag 'S'
        pos++  // version
        val count = ((encoded[pos].toInt() and 0xff) shl 8) or (encoded[pos + 1].toInt() and 0xff)
        pos += 2
        repeat(count) {
            pos += 16  // keyId
            pos++      // scheme
            val sigLen = ((encoded[pos].toInt() and 0xff) shl 8) or (encoded[pos + 1].toInt() and 0xff)
            pos += 2
            val sig = encoded.copyOfRange(pos, pos + sigLen)
            pos += sigLen
            return sig
        }
        throw IllegalArgumentException("no signature found in encoded signature")
    }
}
