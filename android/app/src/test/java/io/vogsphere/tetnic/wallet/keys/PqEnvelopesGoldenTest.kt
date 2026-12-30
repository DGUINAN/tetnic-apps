package io.vogsphere.tetnic.wallet.keys

import io.vogsphere.tetnic.wallet.wallet.T42s
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

/**
 * [PqEnvelopes] against main's own golden vectors (app/src/test/resources/golden/t42s-golden.json, generator
 * android/tools/golden-vectors GoldenT42s run against the tetnic): the builders must re-emit the chain's 'K' and
 * 'S' envelope bytes EXACTLY. Pure JVM: no crypto library needed.
 *
 * The golden "user_key" field is the base64 'K' PQPublicKey-set envelope (2475 B: Falcon-512 pk at [7..904),
 * ML-KEM-1024 pk at [907..2475)). The per-vector "signature" field is only the envelope's toString, so the raw
 * signature envelope is read back off each vector's signed body (trailing bin(...) after unsignedWire ‖ 01), exactly
 * the way T42sGoldenTest.signatureEnvelope does it, then re-emitted here from the golden key id + raw sig and from
 * the golden Falcon pk (derived key id).
 */
class PqEnvelopesGoldenTest {
    private val golden = JSONObject(javaClass.getResource("/golden/t42s-golden.json")!!.readText())

    /** Typed strings from the tetnic encoders: "b64:..", "b58:..". (Same helper as T42sGoldenTest.) */
    private fun bytes(s: String): ByteArray {
        val body = s.substringAfterLast(':')
        return when {
            s.contains("b64:") -> Base64.getDecoder().decode(body)
            s.contains("b58:") -> base58(body)
            else -> error("unknown encoding: $s")
        }
    }

    /**
     * (1) Re-emit the golden 'K' envelope byte-for-byte: extract the golden Falcon pk ([7..904)) and ML-KEM pk
     * ([907..2475)) from the user_key field and rebuild the envelope with publicKeyEnvelope().
     */
    @Test fun reproducesTheGoldenUserKeyEnvelope() {
        val goldenEnvelope = bytes(golden.getString("user_key"))
        assertEquals(2475, goldenEnvelope.size)

        // The golden layout, measured (T42sGoldenTest.userKeyEnvelopeStructure): pk at [7..904), kemPk at [907..2475).
        val falconPk = goldenEnvelope.copyOfRange(7, 7 + PqEnvelopes.FALCON_PK_LEN)       // [7..904)
        val kemPk = goldenEnvelope.copyOfRange(907, 907 + PqEnvelopes.ML_KEM_1024_PK_LEN)  // [907..2475)

        val mine = PqEnvelopes.publicKeyEnvelope(falconPk, kemPk)
        assertArrayEquals("rebuilt 'K' envelope is the golden user_key", goldenEnvelope, mine)
        assertEquals(PqEnvelopes.SINGLE_ENTRY_KEY_LEN, mine.size)
    }

    /**
     * (2) Re-emit every vector's 'S' signature envelope byte-for-byte, and pin the key derivation: all vectors are
     * signed with the fixture's one key, so the Falcon pk is taken from the golden user_key envelope and
     * SHA-256(0x11 ‖ pk)[0..16) must equal the key id carried by every read-back signature envelope (and the
     * envelope's toString, "PQ-SIG{<keyid>}").
     */
    @Test fun reproducesTheGoldenSignatureEnvelopes() {
        val key = bytes(golden.getString("user_key"))
        val falconPk = key.copyOfRange(7, 7 + PqEnvelopes.FALCON_PK_LEN)
        val vectors = golden.getJSONArray("vectors")
        assertEquals(4, vectors.length())
        var firstKeyId: ByteArray? = null
        for (i in 0 until vectors.length()) {
            val v = vectors.getJSONObject(i)
            val signedBody = bytes(v.getString("signed_body"))
            val sigEnv = signatureEnvelopeOf(signedBody, bytes(v.getString("unsigned_wire")))

            // Structure of the read-back envelope: header, key id, Falcon scheme, declared raw length.
            val keyId = sigEnv.copyOfRange(4, 4 + PqEnvelopes.KEY_ID_LEN)
            assertEquals(T42s.SIGNATURE_TAG.toByte(), sigEnv[0])
            assertEquals(PqEnvelopes.FORMAT_VERSION, sigEnv[1])
            assertEquals(1, u16(sigEnv, 2))
            assertEquals(PqEnvelopes.FALCON_SCHEME_ID, sigEnv[20])
            assertEquals(sigEnv.size - 23, u16(sigEnv, 21))
            val rawSig = sigEnv.copyOfRange(23, sigEnv.size)

            // The field's toString names this envelope's key id (first 6 bytes, hex).
            val expectedHex = v.getString("signature").substringAfter('{').substringBefore('}')
            assertEquals("toString key id #$i", expectedHex,
                keyId.take(6).joinToString("") { "%02x".format(it.toInt() and 0xFF) })

            // The chain's derived key id covers the Falcon pk only (the tetnic) — pinned against the envelope.
            assertArrayEquals("keyId(0x11, falconPk) #$i", keyId, PqEnvelopes.keyId(PqEnvelopes.FALCON_SCHEME_ID, falconPk))
            // One fixture key signs every vector.
            if (firstKeyId == null) firstKeyId = keyId else assertArrayEquals("fixture signs with one key #$i", firstKeyId, keyId)

            // Re-emit from the golden key id + raw sig (precomputed variant) and from the golden Falcon pk.
            assertArrayEquals("signature envelope from keyId #$i", sigEnv, PqEnvelopes.signatureEnvelopeWithKeyId(keyId, rawSig))
            assertArrayEquals("signature envelope from pk #$i", sigEnv, PqEnvelopes.signatureEnvelope(falconPk, rawSig))
        }
    }

    /** (3) Refusals: wrong key / kem / keyId / sig sizes never emit a malformed envelope. */
    @Test fun refusesWrongSizes() {
        refuses { PqEnvelopes.publicKeyEnvelope(ByteArray(896), ByteArray(PqEnvelopes.ML_KEM_1024_PK_LEN)) }
        refuses { PqEnvelopes.publicKeyEnvelope(ByteArray(PqEnvelopes.FALCON_PK_LEN), ByteArray(1567)) }
        refuses { PqEnvelopes.publicKeyEnvelope(ByteArray(0), ByteArray(0)) }
        refuses { PqEnvelopes.signatureEnvelope(ByteArray(896), ByteArray(655)) }            // short pk
        refuses { PqEnvelopes.signatureEnvelope(ByteArray(PqEnvelopes.FALCON_PK_LEN), ByteArray(0)) } // empty sig
        refuses { PqEnvelopes.signatureEnvelopeWithKeyId(ByteArray(15), ByteArray(655)) }    // short key id
        refuses { PqEnvelopes.signatureEnvelopeWithKeyId(ByteArray(17), ByteArray(655)) }    // long key id
    }

    /** (4) The wallet address derives from the WHOLE rebuilt envelope and equals the golden self_address. */
    @Test fun derivedAddressIsTheGoldenSelfAddress() {
        val self = bytes(golden.getString("self_address"))
        val key = bytes(golden.getString("user_key"))
        val falconPk = key.copyOfRange(7, 7 + PqEnvelopes.FALCON_PK_LEN)
        val kemPk = key.copyOfRange(907, 907 + PqEnvelopes.ML_KEM_1024_PK_LEN)
        val mine = PqEnvelopes.publicKeyEnvelope(falconPk, kemPk)
        assertArrayEquals(self, WalletAddress.derive(T42s.chainIdOf(self), mine))
    }

    // ---- helpers (mirrors of T42sGoldenTest) ----

    private fun refuses(block: () -> Any?) {
        try {
            block()
        } catch (e: IllegalArgumentException) {
            return
        }
        throw AssertionError("expected IllegalArgumentException")
    }

    /** Read the trailing bin(signature envelope) off a signed body: prefix ‖ unsignedWire ‖ 01 ‖ bin(sig). */
    private fun signatureEnvelopeOf(signedBody: ByteArray, unsignedWire: ByteArray): ByteArray {
        val prefixLen = 1 + 9 + 5 // PRESENT + DOMAIN_TET + utf("T42s")
        val off = prefixLen + unsignedWire.size
        require(off < signedBody.size && signedBody[off] == 0x01.toByte()) { "signature presence indicator missing" }
        val (sigLen, vlen) = readVlong(signedBody, off + 1)
        val start = off + 1 + vlen
        require(start + sigLen == signedBody.size.toLong()) { "signature envelope does not run to the end of the body" }
        return signedBody.copyOfRange(start, (start + sigLen).toInt())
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