package io.vogsphere.tetnic.wallet.wallet

import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/**
 * The phone's encoder for a built-in currency transfer: a native `UserSignedArtifact<the tetnic>` ("T42s"),
 * byte-identical to what the tetnic client builds with `ClientContext.createWalletTransferBalance` (the tetnic
 * the tetnic, `UserSignedArtifact.writeTo`, `PoetryContext.writeDynamicArtifact`).
 *
 * A transfer is a SIGNED BYTE STREAM, never JSON. The phone signs [unsignedWire] with the
 * holder's Falcon-512 key; consensus re-verifies the signature, balance and `sends` (txn_count).
 *
 * Since the PQC switch the holder's key is a post-quantum key SET, not a BLS point:
 *   - the user key on the wire is the PQPublicKey-set envelope (`'K'` v1: the holder's Falcon-512 pk plus its
 *     ML-KEM-1024 pk; 2475 bytes for this pair), the same bytes [io.vogsphere.tetnic.wallet.keys.WalletAddress]
 *     hashes into the wallet address;
 *   - the signature on the wire is the PQSignature-set envelope (`'S'` v1), variable length: a 16-byte key id,
 *     the scheme byte, a u16 length, and the raw Falcon-512 signature (653..657 bytes for Falcon-512).
 * Both envelopes use big-endian u16 lengths and are sorted canonically by key id (the tetnic /
 * PQPublicKey / PQSignature); the phone emits the single-entry form.
 *
 * Layout (VOG protocol domain, version 1), measured byte-for-byte against main's own golden vectors
 * (app/src/test/resources/golden/t42s-golden.json, generator android/tools/golden-vectors GoldenT42s):
 *
 *   unsignedWire = bin(userKey envelope) ‖ vlong(sends) ‖ vlong(count) ‖ { bin(address 56 B) ‖ vlong(amount) }*
 *   signedBody   = 01 ‖ DOMAIN_TET ‖ utf("T42s") ‖ unsignedWire ‖ 01 ‖ bin(signature envelope)
 *   withHeader   = 01 ‖ DOMAIN_TET ‖ utf("USERSIGART") ‖ 01 ‖ 00 ‖ utf("T42s") ‖ unsignedWire ‖ 01 ‖ bin(signature envelope)
 *   txId         = SHA-256(withHeader)
 *
 * `01` = presence indicator (artifact / signature present). DOMAIN_TET = `01 ‖ utf("TET") ‖ int32 1` (protocol domain "TET" since 2026-11-29, was "VOG") the first time
 * a domain is written on a stream; a nested artifact in the same domain writes `00` instead.
 */
object T42s {
    const val ARTIFACT_ID = "T42s"
    const val SIGNED_ID = "USERSIGART"

    /** PQPublicKey-set envelope tag ('K' = 0x4B) and PQSignature-set envelope tag ('S' = 0x53) — the tetnic */
    const val USER_KEY_TAG: Byte = 0x4B
    const val SIGNATURE_TAG: Byte = 0x53

    /** chainId (32) ‖ RIPEMD160(SHA256(envelope ‖ "TET" ‖ chainId)) (20) ‖ 4-byte checksum. A wallet address names its home
     *  chain; the chain id = SHA-256 of the founding keychain generation zero. The keyMaterial
     *  hashed into the address is the WHOLE 'K' envelope, not the raw pk (measured against main's vectors). */
    const val ADDRESS_BYTES = 56
    const val CHAIN_ID_BYTES = 32

    /** The home chain of a wallet address: its first 32 bytes (read without verification; verify against the keychain). */
    fun chainIdOf(address: ByteArray): ByteArray {
        require(address.size == ADDRESS_BYTES) { "a wallet address is $ADDRESS_BYTES bytes" }
        return address.copyOfRange(0, CHAIN_ID_BYTES)
    }

    private val DOMAIN_TET = byteArrayOf(0x01) + utf("TET") + byteArrayOf(0, 0, 0, 1)
    private val SAME_DOMAIN = byteArrayOf(0x00)
    private val PRESENT = byteArrayOf(0x01)

    class Transfer(val address: ByteArray, val amount: Long) {
        init {
            require(address.size == ADDRESS_BYTES) { "address must be $ADDRESS_BYTES bytes, got ${address.size}" }
            require(amount > 0) { "amount must be positive" }
        }
    }

    /** The bytes the holder signs (the tetnic). [userKey] is the 'K' PQPublicKey-set envelope. */
    fun unsignedWire(userKey: ByteArray, sends: Long, transfers: List<Transfer>): ByteArray {
        require(userKey.size > 1 && userKey[0] == USER_KEY_TAG) { "user key must be a 'K' PQPublicKey-set envelope" }
        require(sends >= 0) { "sends must be >= 0" }
        require(transfers.isNotEmpty()) { "at least one transfer" }
        val out = ByteArrayOutputStream()
        out.write(bin(userKey)); out.write(vlong(sends)); out.write(vlong(transfers.size.toLong()))
        for (t in transfers) { out.write(bin(t.address)); out.write(vlong(t.amount)) }
        return out.toByteArray()
    }

    /** The signed artifact without the outer type header (`encodeArtifact(ctx, signed, false)`). [signature] is the 'S' PQSignature-set envelope. */
    fun signedBody(unsignedWire: ByteArray, signature: ByteArray): ByteArray =
        PRESENT + DOMAIN_TET + utf(ARTIFACT_ID) + unsignedWire + PRESENT + bin(checkSig(signature))

    /** The signed artifact as submitted (`encodeArtifact(ctx, signed, true)`): what `submit` carries. */
    fun signedWithHeader(unsignedWire: ByteArray, signature: ByteArray): ByteArray =
        PRESENT + DOMAIN_TET + utf(SIGNED_ID) + PRESENT + SAME_DOMAIN + utf(ARTIFACT_ID) +
            unsignedWire + PRESENT + bin(checkSig(signature))

    /** Transaction id the member reports back (`/tx/<id>`): SHA-256 of the submitted bytes. */
    fun txId(signedWithHeader: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(signedWithHeader)

    private fun checkSig(s: ByteArray): ByteArray {
        require(s.size > 1 && s[0] == SIGNATURE_TAG) { "signature must be an 'S' PQSignature-set envelope" }
        return s
    }

    // ---- poetry primitives (tetnic-apis EncodingUtil / ThresholdPoetryStreamWriter) ----

    /** Unsigned variable-length integer: <2^7 one byte; <2^14 `80|hi`; <2^29 `C0|hi` + 3; <2^60 `E0|hi` + 7. */
    fun vlong(n: Long): ByteArray {
        require(n >= 0) { "must be unsigned: $n" }
        return when {
            n < (1L shl 7) -> byteArrayOf(n.toByte())
            n < (1L shl 14) -> be(n, 2).also { it[0] = (it[0].toInt() or 0x80).toByte() }
            n < (1L shl 29) -> be(n, 4).also { it[0] = (it[0].toInt() or 0xC0).toByte() }
            n < (1L shl 60) -> be(n, 8).also { it[0] = (it[0].toInt() or 0xE0).toByte() }
            else -> throw IllegalArgumentException("value too large for a VogonLong: $n")
        }
    }

    fun bin(b: ByteArray): ByteArray = vlong(b.size.toLong()) + b
    fun utf(s: String): ByteArray = bin(s.toByteArray(Charsets.UTF_8))

    private fun be(n: Long, len: Int) = ByteArray(len) { i -> (n ushr (8 * (len - 1 - i))).toByte() }
}