package io.vogsphere.tetnic.wallet.keys

import java.security.MessageDigest

/**
 * The phone's builders for the two PQ envelopes the T42s wire carries (tetnic-wallets, M-11/M-13), byte-identical
 * with the chain's own encoders (vog-pqc `PQPublicKey` / `PQSignature` / the tetnic, all integers big-endian):
 *
 *   'K' PQPublicKey-set  ('K' 0x4B | version 1 | u16 count | count x ( schemeId | u16 pkLen | pk | kemId | u16 kemPkLen | kemPk ))
 *   'S' PQSignature-set  ('S' 0x53 | version 1 | u16 count | count x ( keyId[16] | schemeId | u16 sigLen | sig ))
 *
 * Neither tag nor version is re-declared here as a second authority: [io.vogsphere.tetnic.wallet.wallet.T42s] checks
 * `env[0]` against its own USER_KEY_TAG / SIGNATURE_TAG and FORMAT VERSION 1 figures in neither file's header math;
 * the constants below mirror those two files and the chain's PQCryptoContext sizes. The phone emits the single-entry
 * form; [WalletAddress] hashes the WHOLE 'K' envelope into the
 * 56-byte wallet address. The key id in the 'S' envelope covers the Falcon pk only (the tetnic: first 16 bytes
 * of SHA-256(schemeId ‖ pk)); the ML-KEM pk rides along inside the 'K' entry and is never part of the key id.
 *
 * Vector proof: android/app/src/test/java/io/vogsphere/tetnic/wallet/keys/PqEnvelopesGoldenTest.kt re-emits
 * app/src/test/resources/golden/t42s-golden.json's "user_key" envelope and every vector's signature envelope
 * byte-for-byte from these builders.
 */
object PqEnvelopes {

    /** Envelope tags: mirror of T42s.USER_KEY_TAG / T42s.SIGNATURE_TAG (chain PQPublicKey.TAG / PQSignature.SIGS_TAG). */
    const val USER_KEY_TAG: Byte = 0x4B   // 'K'
    const val SIGNATURE_TAG: Byte = 0x53  // 'S'

    /** Envelope format version — chain PQPublicKey.VERSION / PQSignature.VERSION. Readers keep decoding old versions;
     *  this is the version this writer emits. */
    const val FORMAT_VERSION: Byte = 0x01

    /** Falcon-512 signing scheme id (chain PqScheme.FALCON_512). */
    const val FALCON_SCHEME_ID: Byte = 0x11

    /** ML-KEM-1024 key-encapsulation scheme id (chain PqKemScheme.ML_KEM_1024). */
    const val ML_KEM_1024_ID: Byte = 0x55

    /** Falcon-512 raw public key length (chain PQCryptoContext sizes, as measured in the golden vectors). */
    const val FALCON_PK_LEN = 897

    /** ML-KEM-1024 raw public key length (chain PqKemScheme.ML_KEM_1024.pkLen = 1568, golden-measured). */
    const val ML_KEM_1024_PK_LEN = 1568

    /** The single-entry 'K' envelope is 2475 bytes: 4 header + 2 + 897 + 2 + 1568. */
    const val SINGLE_ENTRY_KEY_LEN = 2475

    /** Key id length (chain the tetnic). */
    const val KEY_ID_LEN = 16

    /**
     * The 'K' PQPublicKey-set envelope, count=1: Falcon-512 [falconPk] (897 B under scheme id 0x11) with its
     * ML-KEM-1024 [kemPk] (1568 B under kem id 0x55). Exactly the 2475-byte user key the T42s unsigned wire carries
     * and [WalletAddress] hashes into the wallet address. Refuses any other key sizes: a short pk cannot be
     * re-verified on-chain and a wrong kemPkLen would misframe the entry.
     */
    fun publicKeyEnvelope(falconPk: ByteArray, kemPk: ByteArray): ByteArray {
        require(falconPk.size == FALCON_PK_LEN) {
            "Falcon-512 public key must be $FALCON_PK_LEN bytes, got ${falconPk.size}"
        }
        require(kemPk.size == ML_KEM_1024_PK_LEN) {
            "ML-KEM-1024 public key must be $ML_KEM_1024_PK_LEN bytes, got ${kemPk.size}"
        }
        val env = ByteArray(SINGLE_ENTRY_KEY_LEN)
        var o = 0
        env[o++] = USER_KEY_TAG
        env[o++] = FORMAT_VERSION
        o = putU16(env, o, 1)                       // count = 1
        env[o++] = FALCON_SCHEME_ID
        o = putU16(env, o, falconPk.size)
        System.arraycopy(falconPk, 0, env, o, falconPk.size); o += falconPk.size
        env[o++] = ML_KEM_1024_ID
        o = putU16(env, o, kemPk.size)
        System.arraycopy(kemPk, 0, env, o, kemPk.size)
        return env
    }

    /**
     * The 'S' PQSignature-set envelope, count=1, for a Falcon-512 signature [sig] over the public key [pk]
     * (897 B): key id derived as [keyId] from the pk, scheme id 0x11, then the raw signature. The chain accepts a
     * raw Falcon-512 signature of any nonzero size up to the liboqs maximum (variable-length encoding, 653..657 B in
     * practice), so this builder only refuses an empty signature (chain PQSignature.decode: `sig.length == 0` is a
     * format error) and lengths that cannot fit the u16 prefix.
     */
    fun signatureEnvelope(pk: ByteArray, sig: ByteArray): ByteArray {
        require(pk.size == FALCON_PK_LEN) {
            "Falcon-512 public key must be $FALCON_PK_LEN bytes, got ${pk.size}"
        }
        return signatureEnvelopeWithKeyId(keyId(FALCON_SCHEME_ID, pk), sig)
    }

    /**
     * The 'S' PQSignature-set envelope from a PRE-COMPUTED key id (callers holding the id off the derived pk, e.g.
     * read back from a received envelope). Distinct name, same erasure as [signatureEnvelope] (two ByteArray
     * parameters), so it cannot overload it. Same layout and size checks: the key id is fixed at
     * [KEY_ID_LEN] bytes; the raw signature is checked for emptiness and u16 fit.
     */
    fun signatureEnvelopeWithKeyId(keyId: ByteArray, sig: ByteArray): ByteArray {
        require(keyId.size == KEY_ID_LEN) { "a PQ key id is $KEY_ID_LEN bytes, got ${keyId.size}" }
        require(sig.isNotEmpty()) { "a PQ signature is never empty (chain PQSignature.decode)" }
        require(sig.size <= 0xFFFF) { "a PQ signature must fit the u16 length prefix: ${sig.size} bytes" }
        val env = ByteArray(23 + sig.size)
        var o = 0
        env[o++] = SIGNATURE_TAG
        env[o++] = FORMAT_VERSION
        o = putU16(env, o, 1)
        System.arraycopy(keyId, 0, env, o, KEY_ID_LEN); o += KEY_ID_LEN
        env[o++] = FALCON_SCHEME_ID
        o = putU16(env, o, sig.size)
        System.arraycopy(sig, 0, env, o, sig.size)
        return env
    }

    /**
     * The chain's PQ key id (the tetnic): the first [KEY_ID_LEN] bytes of SHA-256(schemeId ‖ pk). Covers the
     * signing key only — for a Falcon-512 entry, SHA-256(0x11 ‖ pk)[0..16). Uses the same SHA-256 as
     * [WalletAddress] and T42s (java.security.MessageDigest); no new dependency.
     */
    fun keyId(schemeId: Byte, pk: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(schemeId)
        md.update(pk)
        return md.digest().copyOfRange(0, KEY_ID_LEN)
    }

    /** Big-endian u16 at [off] (chain the tetnic); returns the offset after it. */
    private fun putU16(b: ByteArray, off: Int, v: Int): Int {
        require(v in 0..0xFFFF) { "length out of u16 range: $v" }
        b[off] = (v ushr 8).toByte()
        b[off + 1] = (v and 0xFF).toByte()
        return off + 2
    }
}