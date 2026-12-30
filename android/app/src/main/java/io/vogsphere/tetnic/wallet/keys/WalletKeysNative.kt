package io.vogsphere.tetnic.wallet.keys

/**
 * JNI entry points into libtetnicwalletkeys.so — the wallet's OWN seeded keypair library
 * (source and build script: app/src/main/cpp/walletkeys/). See walletkeys_jni.c there.
 *
 * This library exists apart from libtetnicpqc.so on purpose (Claude, 2026-12-17): its own static
 * liboqs at the release pin with ONLY Falcon-512 + ML-KEM-1024 built in, its own randombytes
 * callback with NO fallback (not armed = abort, never the system's random numbers), and every symbol
 * hidden except the JNI entry points — so its callback can never meet libtetnicpqc.so's when both are
 * loaded in one process. A copy of tetnicpqc_jni.c would drift, and the chain's library has no use for
 * these functions.
 *
 * The Falcon seed is the 64-byte wallet seed from [WalletSeed.derive] (the recovery-word derivation,
 * fixed for ever with the first real wallet). The keypair is derived by the CLEAN variant called BY
 * NAME, so it can never move with a CPU or liboqs change. The ML-KEM seed is the 64-byte d||z from
 * [WalletSeed.deriveKem] (a domain of its own, so neither half reveals the other).
 */
object WalletKeysNative {
    private var loaded = false

    /**
     * Loads the library once. JNI_OnLoad brings up liboqs and installs the no-fallback randombytes
     * hook; from then on every random byte this library draws comes from an armed seed or the process
     * aborts - it never falls back to the system's random numbers.
     */
    fun load() {
        if (!loaded) {
            System.loadLibrary("tetnicwalletkeys")
            loaded = true
        }
    }

    /**
     * [public key, secret key] derived deterministically from the 64-byte wallet seed. Throws
     * IllegalStateException if the seed is not exactly 64 bytes or the algorithm is not Falcon-512.
     */
    external fun sigKeypairSeeded(alg: String, seed: ByteArray): Array<ByteArray>

    /**
     * [public key (ek), secret key (dk)] for ML-KEM-1024, derived deterministically from a 64-byte
     * input d||z (see [WalletSeed.deriveKem]). Throws IllegalStateException if the seed is not exactly
     * 64 bytes or the algorithm is not ML-KEM-1024. Fully deterministic: liboqs's
     * OQS_KEM_ml_kem_1024_keypair_derand draws no system randomness (FIPS 203 KeyGen_internal(d, z)),
     * so the same seed always yields the same [ek, dk].
     */
    external fun kemKeypairSeeded(alg: String, seed: ByteArray): Array<ByteArray>
}