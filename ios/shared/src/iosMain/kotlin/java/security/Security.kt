@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package java.security

import kotlinx.cinterop.*
import platform.CoreCrypto.*
import platform.Security.*

open class GeneralSecurityException(message: String? = null, cause: Throwable? = null) : Exception(message, cause)

class MessageDigest private constructor(private val long: Boolean) {
    private val kept = java.io.ByteArrayOutputStream()
    fun update(b: Byte) = kept.write(b.toInt())
    fun update(b: ByteArray) = kept.write(b)
    fun digest(b: ByteArray): ByteArray { update(b); return digest() }
    fun digest(): ByteArray {
        val b = kept.toByteArray(); val out = UByteArray(if (long) CC_SHA512_DIGEST_LENGTH else CC_SHA256_DIGEST_LENGTH)
        if (long) { out.usePinned { o -> if (b.isEmpty()) CC_SHA512(null, 0u, o.addressOf(0)) else b.usePinned { CC_SHA512(it.addressOf(0), b.size.toUInt(), o.addressOf(0)) } }; return out.asByteArray() }
        out.usePinned { o -> if (b.isEmpty()) CC_SHA256(null, 0u, o.addressOf(0)) else b.usePinned { CC_SHA256(it.addressOf(0), b.size.toUInt(), o.addressOf(0)) } }
        return out.asByteArray()
    }
    companion object {
        fun getInstance(name: String): MessageDigest = when (name) { "SHA-256" -> MessageDigest(false); "SHA-512" -> MessageDigest(true); else -> throw GeneralSecurityException("$name MessageDigest not available") }
        /** Looks at every byte, whatever differs. */
        fun isEqual(a: ByteArray, b: ByteArray): Boolean { if (a.size != b.size) return false; var d = 0; for (i in a.indices) d = d or (a[i].toInt() xor b[i].toInt()); return d == 0 }
    }
}

/** All numbers come from the system's generator; the seed of the parent is not used. */
class SecureRandom : java.util.Random(0L) {
    override fun nextBytes(b: ByteArray) { if (b.isNotEmpty()) b.usePinned { if (SecRandomCopyBytes(kSecRandomDefault, b.size.toULong(), it.addressOf(0)) != errSecSuccess) throw GeneralSecurityException("No random bytes") } }
    override fun next(bits: Int): Int { val b = ByteArray(4); nextBytes(b); var v = 0; for (x in b) v = (v shl 8) or (x.toInt() and 0xFF); return v ushr (32 - bits) }
}
