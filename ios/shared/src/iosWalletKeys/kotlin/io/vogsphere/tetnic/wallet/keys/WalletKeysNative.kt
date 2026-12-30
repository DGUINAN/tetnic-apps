package io.vogsphere.tetnic.wallet.keys

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.plus
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import walletkeys.native.WKI_SIG_MAX
import walletkeys.native.wki_init
import walletkeys.native.wki_kem_keypair_seeded
import walletkeys.native.wki_kem_lengths
import walletkeys.native.wki_sig_keypair_seeded
import walletkeys.native.wki_sig_lengths
import walletkeys.native.wki_sig_sign_seeded
import walletkeys.native.wki_sig_verify

/**
 * The iPhone's seeded keypair library, through the cinterop def in `ios/native/walletkeys/` (Prax, 2026-12-27,
 * Claude's card 67d348224e6e). This file is compiled INSTEAD of the `iosMain` stub when the library exists:
 * one switch, `WALLETKEYS_LIB_DIR`, in `ios/shared/build.gradle.kts` — nothing else is edited.
 *
 * The derivation is not here. It is `android/app/src/main/cpp/walletkeys/walletkeys_core.inc`, the same code
 * Android's library is built from, checked old-against-new over 1000 seeds (public key, secret key and address
 * equal) and against the 45 published vectors. This file only asks the library for the sizes, hands it the
 * seed, and takes the two keys back.
 *
 * Same shape as Android's `WalletKeysNative`: `load()` once, then `sigKeypairSeeded` / `kemKeypairSeeded`
 * returning `[publicKey, secretKey]`, and an `IllegalStateException` with the SAME sentence Android gives for
 * the same bad input — the refusals are part of the gate.
 */
@OptIn(ExperimentalForeignApi::class)
object WalletKeysNative {
    private var loaded = false

    /** Brings up liboqs and installs the wallet's no-fallback randombytes callback. */
    fun load() {
        if (!loaded) {
            wki_init()
            loaded = true
        }
    }

    /** [public key, secret key] from the 64-byte wallet seed. Falcon-512 only. */
    fun sigKeypairSeeded(alg: String, seed: ByteArray): Array<ByteArray> = keypair(alg, seed, sig = true)

    /** [public key (ek), secret key (dk)] from the 64-byte KEM seed d||z. ML-KEM-1024 only. */
    fun kemKeypairSeeded(alg: String, seed: ByteArray): Array<ByteArray> = keypair(alg, seed, sig = false)

    private fun keypair(alg: String, seed: ByteArray, sig: Boolean): Array<ByteArray> = memScoped {
        load()
        // The library is asked for the sizes; no length is guessed in Kotlin.
        val pkLen = alloc<IntVar>()
        val skLen = alloc<IntVar>()
        val sizes = if (sig) wki_sig_lengths(alg, pkLen.ptr, skLen.ptr) else wki_kem_lengths(alg, pkLen.ptr, skLen.ptr)
        if (sizes != 0) throw IllegalStateException(message(sizes, sig))

        // An empty seed has no first byte to hand over; the refusal is the library's own sentence.
        if (seed.isEmpty()) throw IllegalStateException(message(WK_ERR_SEEDLEN, sig))

        val pkBuf = allocArray<UByteVar>(pkLen.value)
        val skBuf = allocArray<UByteVar>(skLen.value)
        try {
            val rc = seed.usePinned { s ->
                if (sig) wki_sig_keypair_seeded(
                    alg, s.addressOf(0).reinterpret(), seed.size,
                    pkBuf, pkLen.value, pkLen.ptr, skBuf, skLen.value, skLen.ptr,
                ) else wki_kem_keypair_seeded(
                    alg, s.addressOf(0).reinterpret(), seed.size,
                    pkBuf, pkLen.value, pkLen.ptr, skBuf, skLen.value, skLen.ptr,
                )
            }
            if (rc != 0) throw IllegalStateException(message(rc, sig))
            arrayOf(
                ByteArray(pkLen.value) { (pkBuf + it)!!.pointed.value.toByte() },
                ByteArray(skLen.value) { (skBuf + it)!!.pointed.value.toByte() },
            )
        } finally {
            // The secret key buffer is wiped after use, also on an error: the arena is freed with this call, and
            // nothing of the key is left in it for the next allocation to find. The copy handed to the caller is
            // the caller's to wipe — WalletStore zeroes what it seals, as on Android.
            for (i in 0 until skLen.value) (skBuf + i)!!.pointed.value = 0u.toUByte()
        }
    }

    /** The signature of a payment, as Android's library makes it for the same key, message and seed. */
    fun sign(alg: String, sk: ByteArray, msg: ByteArray, seed: ByteArray): ByteArray = memScoped {
        load()
        if (sk.isEmpty() || msg.isEmpty() || seed.isEmpty()) throw IllegalStateException("liboqs: a key, message or signature could not be copied")
        val out = allocArray<UByteVar>(WKI_SIG_MAX); val n = alloc<IntVar>()
        val rc = sk.usePinned { k -> msg.usePinned { m -> seed.usePinned { s ->
            wki_sig_sign_seeded(alg, k.addressOf(0).reinterpret(), sk.size, m.addressOf(0).reinterpret(), msg.size,
                s.addressOf(0).reinterpret(), seed.size, out, WKI_SIG_MAX, n.ptr)
        } } }
        if (rc != 0) throw IllegalStateException("The payment could not be signed (code $rc).")
        ByteArray(n.value) { (out + it)!!.pointed.value.toByte() }
    }

    fun verify(alg: String, pk: ByteArray, msg: ByteArray, sig: ByteArray): Boolean {
        load()
        if (pk.isEmpty() || msg.isEmpty() || sig.isEmpty()) return false
        return pk.usePinned { p -> msg.usePinned { m -> sig.usePinned { s ->
            wki_sig_verify(alg, p.addressOf(0).reinterpret(), pk.size, m.addressOf(0).reinterpret(), msg.size, s.addressOf(0).reinterpret(), sig.size)
        } } } == 0
    }

    // The library's answer codes, and the sentences Android gives for them. Kept word for word with
    // walletkeys_jni.c: gate 3 is "same input, same sentence, in both".
    private const val WK_ERR_ALG = 1
    private const val WK_ERR_NOALG = 2
    private const val WK_ERR_SEEDLEN = 3
    private const val WK_ERR_NOMEM = 4
    private const val WK_ERR_SEEDNOMEM = 6

    private fun message(rc: Int, sig: Boolean): String = when {
        rc == WK_ERR_ALG && sig -> "walletkeys: only Falcon-512 is supported by this library"
        rc == WK_ERR_ALG -> "walletkeys: only ML-KEM-1024 is supported by kemKeypairSeeded"
        rc == WK_ERR_NOALG && sig -> "liboqs: Falcon-512 not enabled"
        rc == WK_ERR_NOALG -> "liboqs: ML-KEM-1024 not enabled"
        rc == WK_ERR_SEEDLEN && sig -> "wallet seed must be 64 bytes"
        rc == WK_ERR_SEEDLEN -> "KEM seed must be 64 bytes"
        rc == WK_ERR_NOMEM -> "keypair buffers: out of memory"
        rc == WK_ERR_SEEDNOMEM && sig -> "wallet seed: out of memory"
        rc == WK_ERR_SEEDNOMEM -> "KEM seed: out of memory"
        sig -> "wallet keypair failed"
        else -> "KEM keypair failed"
    }
}
