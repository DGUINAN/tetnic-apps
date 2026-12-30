package java.math

/** Whole and decimal numbers of any size, as far as the app uses java.math. Sign and magnitude, 32 bits per limb, lowest first. */
class BigInteger private constructor(private val sign: Int, private val mag: IntArray) : Number(), Comparable<BigInteger> {
    constructor(text: String) : this(text, 10)
    constructor(text: String, radix: Int) : this(parse(text, radix))
    constructor(sign: Int, bytes: ByteArray) : this(if (bytes.all { it.toInt() == 0 }) 0 else sign, unsigned(bytes))
    constructor(bytes: ByteArray) : this(fromTwos(bytes))
    private constructor(o: BigInteger) : this(o.sign, o.mag)

    fun signum() = sign
    fun negate() = BigInteger(-sign, mag)
    fun abs() = if (sign < 0) negate() else this
    fun add(o: BigInteger): BigInteger = when {
        o.sign == 0 -> this
        sign == 0 -> o
        sign == o.sign -> of(sign, plus(mag, o.mag))
        else -> cmp(mag, o.mag).let { if (it == 0) ZERO else if (it > 0) of(sign, minus(mag, o.mag)) else of(o.sign, minus(o.mag, mag)) }
    }
    fun subtract(o: BigInteger) = add(o.negate())
    fun multiply(o: BigInteger): BigInteger {
        if (sign == 0 || o.sign == 0) return ZERO
        val r = IntArray(mag.size + o.mag.size)
        for (i in mag.indices) {
            var carry = 0L; val a = mag[i].toLong() and M
            for (j in o.mag.indices) { val t = a * (o.mag[j].toLong() and M) + (r[i + j].toLong() and M) + carry; r[i + j] = t.toInt(); carry = t ushr 32 }
            r[i + o.mag.size] = carry.toInt()
        }
        return of(sign * o.sign, r)
    }
    fun divideAndRemainder(o: BigInteger): Array<BigInteger> {
        if (o.sign == 0) throw ArithmeticException("BigInteger divide by zero")
        if (cmp(mag, o.mag) < 0) return arrayOf(ZERO, this)
        val q = IntArray(mag.size)
        if (o.mag.size == 1) {
            val d = (o.mag[0].toLong() and M).toULong(); var rem = 0uL
            for (i in mag.indices.reversed()) { val cur = (rem shl 32) or (mag[i].toLong() and M).toULong(); q[i] = (cur / d).toInt(); rem = cur % d }
            return arrayOf(of(sign * o.sign, q), of(sign, intArrayOf(rem.toInt())))
        }
        var rem = IntArray(0)                                   // bit by bit: the numbers of the app are small
        for (b in bitLength(mag) - 1 downTo 0) {
            rem = shiftLeftOne(rem, (mag[b ushr 5] ushr (b and 31)) and 1)
            if (cmp(rem, o.mag) >= 0) { rem = trim(minus(rem, o.mag)); q[b ushr 5] = q[b ushr 5] or (1 shl (b and 31)) }
        }
        return arrayOf(of(sign * o.sign, q), of(sign, rem))
    }
    fun divide(o: BigInteger) = divideAndRemainder(o)[0]
    fun remainder(o: BigInteger) = divideAndRemainder(o)[1]
    fun mod(m: BigInteger): BigInteger { if (m.sign <= 0) throw ArithmeticException("BigInteger: modulus not positive"); val r = remainder(m); return if (r.sign < 0) r.add(m) else r }
    fun pow(e: Int): BigInteger { if (e < 0) throw ArithmeticException("Negative exponent"); var r = ONE; var b = this; var n = e; while (n > 0) { if (n and 1 == 1) r = r.multiply(b); n = n shr 1; if (n > 0) b = b.multiply(b) }; return r }
    fun testBit(n: Int): Boolean = if (sign >= 0) n ushr 5 < mag.size && (mag[n ushr 5] ushr (n and 31)) and 1 == 1 else !negate().subtract(ONE).testBit(n)
    fun bitLength(): Int = if (sign >= 0) bitLength(mag) else bitLength(negate().subtract(ONE).mag)
    fun max(o: BigInteger) = if (this >= o) this else o
    fun min(o: BigInteger) = if (this <= o) this else o

    /** Two's complement, highest byte first, as short as possible: the same bytes as Java's. */
    fun toByteArray(): ByteArray {
        val n = bitLength() / 8 + 1
        val base = if (sign < 0) negate().subtract(ONE) else this
        return ByteArray(n) { k -> val i = n - 1 - k; val v = if (i / 4 < base.mag.size) (base.mag[i / 4] ushr (8 * (i % 4))) and 0xFF else 0; (if (sign < 0) v.inv() else v).toByte() }
    }

    override fun toLong(): Long { val v = (mag.getOrElse(0) { 0 }.toLong() and M) or (mag.getOrElse(1) { 0 }.toLong() shl 32); return if (sign < 0) -v else v }
    override fun toInt() = toLong().toInt()
    override fun toShort() = toLong().toShort()
    override fun toByte() = toLong().toByte()
    override fun toDouble() = toString().toDouble()
    override fun toFloat() = toDouble().toFloat()
    fun longValueExact(): Long { if (bitLength() > 63) throw ArithmeticException("BigInteger out of long range"); return toLong() }
    fun intValueExact(): Int { if (bitLength() > 31) throw ArithmeticException("BigInteger out of int range"); return toInt() }

    override fun compareTo(other: BigInteger): Int = if (sign != other.sign) sign.compareTo(other.sign) else cmp(mag, other.mag) * sign
    override fun equals(other: Any?) = other is BigInteger && compareTo(other) == 0
    override fun hashCode() = mag.contentHashCode() * sign
    override fun toString() = toString(10)
    fun toString(radix: Int): String {
        if (sign == 0) return "0"
        val out = StringBuilder(); var v = abs(); val r = valueOf(radix.toLong())
        while (v.sign != 0) { val (q, d) = v.divideAndRemainder(r); out.append(d.toInt().digitToChar(radix).lowercaseChar()); v = q }
        if (sign < 0) out.append('-')
        return out.reverse().toString()
    }

    companion object {
        private const val M = 0xFFFFFFFFL
        val ZERO = BigInteger(0, IntArray(0))
        val ONE = BigInteger(1, intArrayOf(1))
        val TWO = BigInteger(1, intArrayOf(2))
        val TEN = BigInteger(1, intArrayOf(10))
        fun valueOf(v: Long): BigInteger = if (v == 0L) ZERO else { val a = if (v < 0) -v else v; of(if (v < 0) -1 else 1, intArrayOf(a.toInt(), (a ushr 32).toInt())) }
        private fun of(sign: Int, mag: IntArray): BigInteger { val t = trim(mag); return if (t.isEmpty()) ZERO else BigInteger(sign, t) }
        private fun trim(a: IntArray): IntArray { var n = a.size; while (n > 0 && a[n - 1] == 0) n--; return if (n == a.size) a else a.copyOf(n) }
        private fun cmp(a: IntArray, b: IntArray): Int { if (a.size != b.size) return a.size.compareTo(b.size); for (i in a.indices.reversed()) if (a[i] != b[i]) return a[i].toUInt().compareTo(b[i].toUInt()); return 0 }
        private fun plus(a: IntArray, b: IntArray): IntArray { val n = maxOf(a.size, b.size); val r = IntArray(n + 1); var c = 0L
            for (i in 0..n) { val t = (a.getOrElse(i) { 0 }.toLong() and M) + (b.getOrElse(i) { 0 }.toLong() and M) + c; r[i] = t.toInt(); c = t ushr 32 }; return r }
        private fun minus(a: IntArray, b: IntArray): IntArray { val r = IntArray(a.size); var c = 0L
            for (i in a.indices) { val t = (a[i].toLong() and M) - (b.getOrElse(i) { 0 }.toLong() and M) + c; r[i] = t.toInt(); c = t shr 32 }; return r }
        private fun bitLength(a: IntArray) = if (a.isEmpty()) 0 else 32 * a.size - a.last().countLeadingZeroBits()
        private fun shiftLeftOne(a: IntArray, low: Int): IntArray { val r = IntArray(a.size + 1); var c = low; for (i in a.indices) { r[i] = (a[i] shl 1) or c; c = a[i] ushr 31 }; r[a.size] = c; return trim(r) }
        private fun unsigned(b: ByteArray): IntArray { val r = IntArray((b.size + 3) / 4); for (k in b.indices) { val i = b.size - 1 - k; r[i / 4] = r[i / 4] or ((b[k].toInt() and 0xFF) shl (8 * (i % 4))) }; return trim(r) }
        private fun fromTwos(b: ByteArray): BigInteger { if (b.isEmpty()) throw NumberFormatException("Zero length BigInteger")
            return if (b[0] >= 0) of(1, unsigned(b)) else of(1, unsigned(ByteArray(b.size) { b[it].toInt().inv().toByte() })).add(ONE).negate() }
        private fun parse(text: String, radix: Int): BigInteger {
            val neg = text.startsWith("-"); val d = if (neg || text.startsWith("+")) text.substring(1) else text
            if (d.isEmpty()) throw NumberFormatException("For input string: \"$text\"")
            var v = ZERO; val r = valueOf(radix.toLong())
            for (c in d) v = v.multiply(r).add(valueOf((c.digitToIntOrNull(radix) ?: throw NumberFormatException("For input string: \"$text\"")).toLong()))
            return if (neg) v.negate() else v
        }
    }
}

enum class RoundingMode { UP, DOWN, CEILING, FLOOR, HALF_UP, HALF_DOWN, HALF_EVEN, UNNECESSARY }

class MathContext(val precision: Int, val roundingMode: RoundingMode = RoundingMode.HALF_UP) {
    companion object {
        val UNLIMITED = MathContext(0); val DECIMAL32 = MathContext(7, RoundingMode.HALF_EVEN)
        val DECIMAL64 = MathContext(16, RoundingMode.HALF_EVEN); val DECIMAL128 = MathContext(34, RoundingMode.HALF_EVEN)
    }
}

class BigDecimal(private val value: BigInteger, private val scale: Int) : Number(), Comparable<BigDecimal> {
    constructor(v: BigInteger) : this(v, 0)
    constructor(v: Int) : this(BigInteger.valueOf(v.toLong()), 0)
    constructor(v: Long) : this(BigInteger.valueOf(v), 0)
    /** The exact value of the Double, as Java does it, not its short text. */
    constructor(d: Double) : this(exact(d))
    constructor(text: String) : this(parse(text))
    private constructor(o: BigDecimal) : this(o.value, o.scale)

    fun scale() = scale
    fun unscaledValue() = value
    fun signum() = value.signum()
    fun precision() = if (value.signum() == 0) 1 else value.abs().toString().length
    fun negate() = BigDecimal(value.negate(), scale)
    fun abs() = BigDecimal(value.abs(), scale)
    private fun at(s: Int): BigInteger = value.multiply(BigInteger.TEN.pow(s - scale))
    fun add(o: BigDecimal): BigDecimal { val s = maxOf(scale, o.scale); return BigDecimal(at(s).add(o.at(s)), s) }
    fun subtract(o: BigDecimal) = add(o.negate())
    fun multiply(o: BigDecimal) = BigDecimal(value.multiply(o.value), scale + o.scale)
    fun multiply(o: BigDecimal, mc: MathContext) = multiply(o).round(mc)
    fun pow(n: Int) = BigDecimal(value.pow(n), scale * n)
    fun divide(o: BigDecimal, newScale: Int, mode: RoundingMode): BigDecimal {
        if (o.signum() == 0) throw ArithmeticException("Division by zero")
        val shift = newScale - scale + o.scale
        val n = if (shift >= 0) value.multiply(BigInteger.TEN.pow(shift)) else value
        val d = if (shift < 0) o.value.multiply(BigInteger.TEN.pow(-shift)) else o.value
        return BigDecimal(rounded(n, d, mode), newScale)
    }
    fun divide(o: BigDecimal, mode: RoundingMode) = divide(o, scale, mode)
    fun divide(o: BigDecimal, mc: MathContext): BigDecimal {
        if (mc.precision == 0) return divide(o)
        if (o.signum() == 0) throw ArithmeticException("Division by zero")
        if (signum() == 0) return BigDecimal(BigInteger.ZERO, scale - o.scale)
        val s = mc.precision + 3 + (o.precision() - o.scale) - (precision() - scale)
        val down = divide(o, s, RoundingMode.DOWN)                                  // some digits more, and whether anything is left below them
        val exact = down.multiply(o).compareTo(this) == 0
        var r = if (exact) down else BigDecimal(down.value.multiply(BigInteger.TEN).add(BigInteger.valueOf(signum().toLong() * o.signum())), s + 1)
        r = r.round(mc)
        val prefer = scale - o.scale
        while (exact && r.scale > prefer) { val (q, m) = r.value.divideAndRemainder(BigInteger.TEN); if (m.signum() != 0) break; r = BigDecimal(q, r.scale - 1) }
        return r
    }
    fun divide(o: BigDecimal): BigDecimal {
        val r = divide(o, MathContext(maxOf(precision() + (10 * o.precision() + 2) / 3, 40), RoundingMode.DOWN))
        if (r.multiply(o).compareTo(this) != 0) throw ArithmeticException("Non-terminating decimal expansion; no exact representable decimal result.")
        return r
    }
    fun remainder(o: BigDecimal): BigDecimal { val s = maxOf(scale, o.scale); return BigDecimal(at(s).remainder(o.at(s)), s) }
    fun setScale(s: Int, mode: RoundingMode = RoundingMode.UNNECESSARY) = if (s >= scale) BigDecimal(at(s), s) else BigDecimal(rounded(value, BigInteger.TEN.pow(scale - s), mode), s)
    fun round(mc: MathContext): BigDecimal { var r = this; while (mc.precision > 0 && r.precision() > mc.precision) r = r.setScale(r.scale - (r.precision() - mc.precision), mc.roundingMode); return r }
    fun movePointLeft(n: Int): BigDecimal { val r = BigDecimal(value, scale + n); return if (r.scale < 0) r.setScale(0) else r }
    fun movePointRight(n: Int) = movePointLeft(-n)
    fun stripTrailingZeros(): BigDecimal {
        if (value.signum() == 0) return ZERO
        var v = value; var s = scale
        while (true) { val (q, r) = v.divideAndRemainder(BigInteger.TEN); if (r.signum() != 0) return BigDecimal(v, s); v = q; s-- }
    }
    fun max(o: BigDecimal) = if (this >= o) this else o
    fun min(o: BigDecimal) = if (this <= o) this else o
    fun toBigInteger(): BigInteger = setScale(0, RoundingMode.DOWN).value
    fun toBigIntegerExact(): BigInteger = setScale(0, RoundingMode.UNNECESSARY).value
    fun longValueExact(): Long = toBigIntegerExact().longValueExact()
    fun intValueExact(): Int = toBigIntegerExact().intValueExact()

    override fun toLong() = toBigInteger().toLong()
    override fun toInt() = toLong().toInt()
    override fun toShort() = toLong().toShort()
    override fun toByte() = toLong().toByte()
    override fun toDouble() = toString().toDouble()
    override fun toFloat() = toDouble().toFloat()

    override fun compareTo(other: BigDecimal): Int { val s = maxOf(scale, other.scale); return at(s).compareTo(other.at(s)) }
    override fun equals(other: Any?) = other is BigDecimal && other.scale == scale && other.value == value
    override fun hashCode() = 31 * value.hashCode() + scale

    fun toPlainString(): String {
        if (scale <= 0) return if (value.signum() == 0) "0" else value.toString() + "0".repeat(-scale)
        val d = value.abs().toString().padStart(scale + 1, '0')
        return (if (value.signum() < 0) "-" else "") + d.substring(0, d.length - scale) + "." + d.substring(d.length - scale)
    }
    override fun toString(): String {
        val d = value.abs().toString(); val e = -scale.toLong() + (d.length - 1)
        if (scale >= 0 && e >= -6) return toPlainString()
        return (if (value.signum() < 0) "-" else "") + d[0] + (if (d.length > 1) "." + d.substring(1) else "") + (if (e != 0L) "E" + (if (e > 0) "+" else "") + e else "")
    }

    companion object {
        val ZERO = BigDecimal(BigInteger.ZERO, 0)
        val ONE = BigDecimal(BigInteger.ONE, 0)
        val TEN = BigDecimal(BigInteger.TEN, 0)
        fun valueOf(v: Long) = BigDecimal(BigInteger.valueOf(v), 0)
        fun valueOf(v: Long, scale: Int) = BigDecimal(BigInteger.valueOf(v), scale)
        fun valueOf(v: Double) = BigDecimal(v.toString())
        private fun exact(d: Double): BigDecimal {
            if (d.isNaN() || d.isInfinite()) throw NumberFormatException("Infinite or NaN")
            val bits = d.toRawBits(); val e = ((bits ushr 52) and 0x7FF).toInt()
            var m = if (e == 0) (bits and ((1L shl 52) - 1)) shl 1 else (bits and ((1L shl 52) - 1)) or (1L shl 52)
            if (m == 0L) return ZERO
            var x = e - 1075
            while (m and 1L == 0L) { m = m shr 1; x++ }
            val v = BigInteger.valueOf(if (bits < 0) -m else m)
            return if (x >= 0) BigDecimal(v.multiply(BigInteger.TWO.pow(x)), 0) else BigDecimal(v.multiply(BigInteger("5").pow(-x)), -x)
        }
        private fun rounded(n: BigInteger, d: BigInteger, mode: RoundingMode): BigInteger {
            val (q, r) = n.divideAndRemainder(d)
            if (r.signum() == 0) return q
            val sign = n.signum() * d.signum(); val half = r.abs().multiply(BigInteger.TWO).compareTo(d.abs())
            val away = when (mode) {
                RoundingMode.UP -> true; RoundingMode.DOWN -> false
                RoundingMode.CEILING -> sign > 0; RoundingMode.FLOOR -> sign < 0
                RoundingMode.HALF_UP -> half >= 0; RoundingMode.HALF_DOWN -> half > 0
                RoundingMode.HALF_EVEN -> half > 0 || half == 0 && q.testBit(0)
                RoundingMode.UNNECESSARY -> throw ArithmeticException("Rounding necessary")
            }
            return if (away) q.add(BigInteger.valueOf(sign.toLong())) else q
        }
        private fun parse(text: String): BigDecimal {
            val e = text.indexOfFirst { it == 'e' || it == 'E' }
            val m = if (e < 0) text else text.substring(0, e)
            val exp = if (e < 0) 0 else text.substring(e + 1).removePrefix("+").toIntOrNull() ?: throw NumberFormatException(text)
            val dot = m.indexOf('.')
            val digits = if (dot < 0) m else m.removeRange(dot, dot + 1)
            return BigDecimal(BigInteger(digits), (if (dot < 0) 0 else m.length - dot - 1) - exp)
        }
    }
}
