package io.vogsphere.tetnic.wallet.keys

import java.security.MessageDigest

/**
 * The wallet address derivation, byte-for-byte the tetnic
 * (the tetnic). A wallet address is 56 bytes and names its home chain:
 *
 *   hash     = RIPEMD160( SHA256( keyMaterial ‖ "TET" ‖ chainId ) )        (20 bytes)
 *   extended = chainId ‖ hash                                              (52 bytes)
 *   chk4     = SHA256( SHA256( extended ‖ "TET" ) )[0..4]                  ( 4 bytes)
 *   address  = extended ‖ chk4                                             (56 bytes)
 *
 * `WALLET_ADDRESS_NONCE` on the chain is the UTF-8 bytes of "TET"; the chain id is the
 * first 32 bytes of the address and is the SHA-256 root of the founding keychain (TetnicEntry.keychainRoot on the
 * phone). The phone carries no RIPEMD160 in any dependency, so [Ripemd160] supplies the hash here. The chain's
 * parse side (the tetnic) re-derives chk4 the same way, so a derived address always
 * validates its own checksum. keyMaterial is the holder's PQPublicKey-set envelope — the same "K"-set bytes the
 * T42s wire carries as its user key, NOT the raw signing key. Confirmed byte-exact against the chain's golden
 * vectors (2026-12-17, run on main 932d9ea6a): hashing the 2475-byte Falcon-512+ML-KEM-1024 envelope reproduces
 * the vector address's hash20 (82a71712de239949e0a735e1b275c8dac68bb921) and chk4 (e91376f3); the raw 897-byte
 * Falcon pk does not.
 */
object WalletAddress {

    const val CHAIN_ID_BYTES = 32
    const val ADDRESS_BYTES = 56

    /** The chain's WALLET_ADDRESS_NONCE: the UTF-8 bytes of "TET". */
    private val NONCE: ByteArray = "TET".toByteArray(Charsets.UTF_8)

    /** The wallet address of [keyMaterial] (the holder's public key bytes) on chain [chainId]. */
    fun derive(chainId: ByteArray, keyMaterial: ByteArray): ByteArray {
        require(chainId.size == CHAIN_ID_BYTES) { "a chain id is $CHAIN_ID_BYTES bytes, got ${chainId.size}" }
        require(keyMaterial.isNotEmpty()) { "no key material" }
        val hash = Ripemd160.getHash(sha256(keyMaterial, NONCE, chainId))
        val extended = concat(chainId, hash)
        val chk4 = sha256d(extended, NONCE).copyOfRange(0, 4)
        return concat(extended, chk4)
    }

    /** The home chain id of an address: its first 32 bytes (read without verification). */
    fun chainIdOf(address: ByteArray): ByteArray {
        require(address.size == ADDRESS_BYTES) { "a wallet address is $ADDRESS_BYTES bytes, got ${address.size}" }
        return address.copyOfRange(0, CHAIN_ID_BYTES)
    }

    /** The address's own 4-byte checksum, re-derived from the first 52 bytes (what the chain's parse checks). */
    fun checksumOf(address: ByteArray): ByteArray {
        require(address.size == ADDRESS_BYTES) { "a wallet address is $ADDRESS_BYTES bytes, got ${address.size}" }
        return sha256d(address.copyOfRange(0, CHAIN_ID_BYTES + 20), NONCE).copyOfRange(0, 4)
    }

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
        for (p in parts) {
            System.arraycopy(p, 0, out, off, p.size)
            off += p.size
        }
        return out
    }
}