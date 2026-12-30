package io.vogsphere.tetnic.wallet.wallet

import io.vogsphere.crypto.pq.oqs.OqsJNI
import java.security.MessageDigest

/**
 * Post-quantum signing on the phone: loads libtetnicpqc.so (liboqs statically linked) and signs
 * with Falcon-512, byte-identical with vog-pqc on the JVM.
 *
 * The JNI surface is the same as OqsJNI in vog-pqc.
 * Deterministic signing: seed = SHA-512("TETNIC-PQ-DETERMINISTIC-SIGN-v1" || encoded_secret_key || message).
 *
 * Pure Kotlin, JVM-testable.
 */
object PqSigning {
    fun load() = OqsJNI.load()

    /** SHA-512 of the given parts concatenated. */
    fun sha512(vararg parts: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-512")
        for (p in parts) md.update(p)
        return md.digest()
    }

    /** Deterministic seed: SHA-512(DET_DOMAIN || encoded_secret_key || message). */
    fun deterministicSeed(encodedSecretKey: ByteArray, message: ByteArray): ByteArray {
        val domain = "TETNIC-PQ-DETERMINISTIC-SIGN-v1".toByteArray(Charsets.US_ASCII)
        return sha512(domain, encodedSecretKey, message)
    }

    /** Sign a message with a fixed secret key and seed. */
    fun sign(alg: String, secretKey: ByteArray, message: ByteArray, seed: ByteArray): ByteArray {
        load()
        return OqsJNI.sigSign(alg, secretKey, message, seed)
    }

    /** Verify a signature. */
    fun verify(alg: String, publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        load()
        return OqsJNI.sigVerify(alg, publicKey, message, signature)
    }

    /** Hex encoding (lowercase). */
    fun hex(bytes: ByteArray): String {
        val sb = StringBuilder()
        for (b in bytes) sb.append(String.format("%02x", b))
        return sb.toString()
    }

    /** Hex decoding. */
    fun unhex(hex: String): ByteArray {
        val len = hex.length
        val bytes = ByteArray(len / 2)
        for (i in 0 until len step 2) {
            val hi = hexCharToInt(hex[i])
            val lo = hexCharToInt(hex[i + 1])
            bytes[i / 2] = ((hi shl 4) or lo).toByte()
        }
        return bytes
    }

    private fun hexCharToInt(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> throw IllegalArgumentException("Invalid hex char: $c")
    }
}
