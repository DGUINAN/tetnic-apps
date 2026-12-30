@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.io.encoding.ExperimentalEncodingApi::class)
package java.util

import platform.Foundation.*

class Locale(internal val id: String) {
    val language: String get() = id.substringBefore('_')
    val country: String get() = id.substringAfter('_', "")
    fun toLanguageTag() = id.replace('_', '-')
    class Builder { private var l = "en"; private var r = ""
        fun setLanguage(v: String): Builder { l = v; return this }
        fun setRegion(v: String): Builder { r = v; return this }
        fun build() = Locale(if (r.isEmpty()) l else "${l}_$r") }
    companion object {
        val US = Locale("en_US"); val ROOT = Locale("en_US_POSIX"); val ENGLISH = Locale("en")
        fun getDefault() = Locale(NSLocale.currentLocale.localeIdentifier.substringBefore('@'))
    }
}

class Currency private constructor(val currencyCode: String) {
    companion object {
        fun getInstance(code: String): Currency { if (code !in NSLocale.ISOCurrencyCodes) throw IllegalArgumentException(code); return Currency(code) }
        fun getInstance(l: Locale): Currency = Currency(NSLocale(l.id).objectForKey(NSLocaleCurrencyCode) as? String ?: throw IllegalArgumentException(l.id))
    }
}

class UUID private constructor(private val text: String) { override fun toString() = text
    companion object { fun randomUUID() = UUID(NSUUID().UUIDString.lowercase()) } }

object Base64 {
    class Encoder internal constructor(private val b: kotlin.io.encoding.Base64) { fun encodeToString(v: ByteArray) = b.encode(v)
        fun withoutPadding() = Encoder(b.withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT)) }
    class Decoder internal constructor(private val b: kotlin.io.encoding.Base64) { fun decode(v: String) = b.decode(v) }
    private val optional = kotlin.io.encoding.Base64.PaddingOption.PRESENT_OPTIONAL
    fun getEncoder() = Encoder(kotlin.io.encoding.Base64.Default)
    fun getDecoder() = Decoder(kotlin.io.encoding.Base64.Default.withPadding(optional))
    fun getUrlEncoder() = Encoder(kotlin.io.encoding.Base64.UrlSafe)
    fun getUrlDecoder() = Decoder(kotlin.io.encoding.Base64.UrlSafe.withPadding(optional))
}

/** The same numbers as Java's for the same seed: the sample pictures look the same on both phones. */
open class Random(seed: Long) {
    constructor(seed: Int) : this(seed.toLong())
    private var s = (seed xor 0x5DEECE66DL) and ((1L shl 48) - 1)
    protected open fun next(bits: Int): Int { s = (s * 0x5DEECE66DL + 0xBL) and ((1L shl 48) - 1); return (s ushr (48 - bits)).toInt() }
    open fun nextInt() = next(32)
    fun nextInt(n: Int): Int { require(n > 0); if (n and -n == n) return ((n.toLong() * next(31)) shr 31).toInt(); while (true) { val b = next(31); val v = b % n; if (b - v + (n - 1) >= 0) return v } }
    open fun nextBytes(b: ByteArray) { var i = 0; while (i < b.size) { var v = nextInt(); repeat(minOf(4, b.size - i)) { b[i++] = v.toByte(); v = v shr 8 } } }
    fun nextLong() = (next(32).toLong() shl 32) + next(32)
    fun nextFloat() = next(24) / (1 shl 24).toFloat()
    fun nextDouble() = ((next(26).toLong() shl 27) + next(27)) * (1.0 / (1L shl 53))
    fun nextBoolean() = next(1) != 0
    private var kept = Double.NaN
    fun nextGaussian(): Double {
        if (!kept.isNaN()) return kept.also { kept = Double.NaN }
        while (true) { val a = 2 * nextDouble() - 1; val b = 2 * nextDouble() - 1; val q = a * a + b * b
            if (q < 1 && q != 0.0) { val m = kotlin.math.sqrt(-2 * kotlin.math.ln(q) / q); kept = b * m; return a * m } }
    }
}

class Date(val time: Long) { constructor() : this(java.lang.System.currentTimeMillis()); internal val ns get() = NSDate.dateWithTimeIntervalSince1970(time / 1000.0) }

class TimeZone internal constructor(internal val ns: NSTimeZone) {
    companion object { fun getTimeZone(id: String) = TimeZone(NSTimeZone.timeZoneWithName(id) ?: NSTimeZone.timeZoneForSecondsFromGMT(0)); fun getDefault() = TimeZone(NSTimeZone.localTimeZone) }
}
