package io.vogsphere.tetnic.wallet.keys

/**
 * The wallet seed behind the recovery words (Claude, M-11 answer card 0d7d4a37e842, 2026-12-17):
 *
 *   seed = SHAKE256( "TETNIC-WALLET-KEY-v1" || entropy(32 bytes) || walletNumber as 4 bytes, big-endian )
 *
 * One word set (the 32 entropy bytes) can hold several wallets: the wallet number selects which one, so the same
 * 24 words restore wallet 0, wallet 1, ... from the same seed input. The domain string "TETNIC-WALLET-KEY-v1" is
 * named for ever — v1 is fixed with the first real wallet, so this constant must never change once a wallet exists.
 *
 * The seed is the input to the phone's native `sigKeypairSeeded(alg, seed)` (Falcon-512), which derives the
 * deterministic keypair. This file is pure and JVM-testable; it holds no key and touches no chain format.
 */
object WalletSeed {

    /**
     * The derivation domain, named for ever (v1). Do not change after the first real wallet. It is absorbed as its
     * UTF-8 bytes — the 20 ASCII bytes of this string, with NO terminating zero (Garkbit, via Claude, 2026-12-17):
     * `TETNIC-WALLET-KEY-v1` is pure ASCII, so UTF-8 and ASCII are the same bytes and there is no NUL at the end.
     */
    const val DOMAIN = "TETNIC-WALLET-KEY-v1"

    /** Default seed length handed to the native Falcon keygen; Claude to confirm the exact length sigKeypairSeeded wants. */
    const val DEFAULT_SEED_BYTES = 64

    /**
     * seed = SHAKE256(DOMAIN || entropy || walletNumber-BE). [entropy] must be [RecoveryWords.ENTROPY_BYTES] bytes;
     * [walletNumber] ranges 0 .. 2^31-1 (the whole range of a Kotlin Int) and is packed as 4 big-endian bytes;
     * a negative wallet number is refused (Garkbit, via Claude, 2026-12-17).
     */
    fun derive(entropy: ByteArray, walletNumber: Int, seedBytes: Int = DEFAULT_SEED_BYTES): ByteArray {
        require(entropy.size == RecoveryWords.ENTROPY_BYTES) { "entropy must be ${RecoveryWords.ENTROPY_BYTES} bytes" }
        require(walletNumber >= 0) { "walletNumber must be 0 .. 2^31-1, got $walletNumber (packed as 4 big-endian bytes)" }
        val input = ByteArray(DOMAIN.length + entropy.size + 4)
        var o = 0
        DOMAIN.toByteArray(Charsets.UTF_8).also { it.copyInto(input, o); o += it.size }
        entropy.copyInto(input, o); o += entropy.size
        input[o] = (walletNumber ushr 24).toByte()
        input[o + 1] = (walletNumber ushr 16).toByte()
        input[o + 2] = (walletNumber ushr 8).toByte()
        input[o + 3] = walletNumber.toByte()
        return Shake256.hash(input, seedBytes)
    }

    /**
     * The ML-KEM derivation domain: [DOMAIN] plus "-kem" (Claude, M-11/M-13), reviewed by Garkbit on 2026-12-17 and
     * in use since 2026-12-21: fixed for ever, exactly like [DOMAIN]. The KEM key half has
     * its own domain so that neither the Falcon seed nor the KEM seed reveals the other: the wallet address is
     * the hash of the WHOLE public-key envelope, so both halves must come from the recovery words or coins would
     * be lost with the phone. Absorbed as its UTF-8 bytes (pure ASCII, no terminating NUL), exactly like [DOMAIN].
     */
    const val KEM_DOMAIN = "TETNIC-WALLET-KEY-v1-kem"

    /**
     * kemSeed = SHAKE256(KEM_DOMAIN || entropy || walletNumber-BE) — the 64-byte d||z input to the native
     * `kemKeypairSeeded("ML-KEM-1024", seed)` (ML-KEM-1024). Same shape and refusals as [derive]: [entropy] must
     * be [RecoveryWords.ENTROPY_BYTES] bytes and a negative [walletNumber] is refused. This is a domain of its
     * own from the Falcon [derive], so the two halves do not reveal each other.
     */
    fun deriveKem(entropy: ByteArray, walletNumber: Int, seedBytes: Int = DEFAULT_SEED_BYTES): ByteArray {
        require(entropy.size == RecoveryWords.ENTROPY_BYTES) { "entropy must be ${RecoveryWords.ENTROPY_BYTES} bytes" }
        require(walletNumber >= 0) { "walletNumber must be 0 .. 2^31-1, got $walletNumber (packed as 4 big-endian bytes)" }
        val input = ByteArray(KEM_DOMAIN.length + entropy.size + 4)
        var o = 0
        KEM_DOMAIN.toByteArray(Charsets.UTF_8).also { it.copyInto(input, o); o += it.size }
        entropy.copyInto(input, o); o += entropy.size
        input[o] = (walletNumber ushr 24).toByte()
        input[o + 1] = (walletNumber ushr 16).toByte()
        input[o + 2] = (walletNumber ushr 8).toByte()
        input[o + 3] = walletNumber.toByte()
        return Shake256.hash(input, seedBytes)
    }
}