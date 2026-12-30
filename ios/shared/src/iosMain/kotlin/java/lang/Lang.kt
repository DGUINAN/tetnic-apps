@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package java.lang

import java.math.BigDecimal
import java.math.RoundingMode
import platform.Foundation.NSDate
import platform.Foundation.NSProcessInfo
import platform.Foundation.timeIntervalSince1970
import kotlinx.coroutines.IO
import kotlinx.coroutines.async

/** What a Kotlin file for Android finds without an import. The build adds `import java.lang.*` to each file of the app. */
object System {
    fun currentTimeMillis(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()
    fun loadLibrary(name: String): Nothing = throw UnsupportedOperationException("$name is not built for the iPhone yet")
    fun nanoTime(): Long = (NSProcessInfo.processInfo.systemUptime * 1e9).toLong()
    fun arraycopy(from: ByteArray, at: Int, to: ByteArray, atTo: Int, n: Int) { from.copyInto(to, atTo, at, at + n) }
}

object Math {
    const val PI = kotlin.math.PI
    fun round(v: Double): Long = kotlin.math.floor(v + 0.5).toLong()
    fun round(v: Float): Int = kotlin.math.floor(v + 0.5f).toInt()
    fun floor(v: Double) = kotlin.math.floor(v)
    fun abs(v: Double) = kotlin.math.abs(v)
    fun abs(v: Float) = kotlin.math.abs(v)
    fun abs(v: Long) = kotlin.math.abs(v)
    fun abs(v: Int) = kotlin.math.abs(v)
    fun floorDiv(a: Long, b: Long) = a.floorDiv(b)
    fun floorDiv(a: Int, b: Int) = a.floorDiv(b)
    fun floorMod(a: Long, b: Long) = a.mod(b)
    fun floorMod(a: Int, b: Int) = a.mod(b)
}

object Integer {
    fun parseInt(s: String, radix: Int = 10): Int = s.toInt(radix)
    fun toBinaryString(v: Int): String = v.toUInt().toString(2)
}
object Character { fun digit(c: Char, radix: Int): Int = c.digitToIntOrNull(radix) ?: -1 }

class Charset internal constructor(internal val name: String)
object Charsets { val UTF_8 = Charset("UTF-8"); val US_ASCII = Charset("US-ASCII"); val ISO_8859_1 = Charset("ISO-8859-1") }

private fun decode(b: ByteArray, from: Int, n: Int, c: Charset): String =
    if (c === Charsets.UTF_8) b.decodeToString(from, from + n)
    else buildString(n) { for (i in from until from + n) { val v = b[i].toInt() and 0xFF; append(if (v < 128 || c === Charsets.ISO_8859_1) v.toChar() else '\uFFFD') } }

fun ByteArray.toString(c: Charset): String = decode(this, 0, size, c)
fun String(b: ByteArray, c: Charset = Charsets.UTF_8): String = decode(b, 0, b.size, c)
fun String(b: ByteArray, from: Int, n: Int, c: Charset = Charsets.UTF_8): String = decode(b, from, n, c)
fun String(c: CharArray): String = c.concatToString()
fun String.toByteArray(c: Charset = Charsets.UTF_8): ByteArray =
    if (c === Charsets.UTF_8) encodeToByteArray()
    else ByteArray(length) { val v = this[it].code; (if (v < (if (c === Charsets.US_ASCII) 128 else 256)) v else '?'.code).toByte() }

fun String.format(vararg args: Any?): String = Format.of(this, args)
fun String.format(locale: java.util.Locale, vararg args: Any?): String = Format.of(this, args)
fun String.Companion.format(pattern: String, vararg args: Any?): String = Format.of(pattern, args)
fun String.Companion.format(locale: java.util.Locale, pattern: String, vararg args: Any?): String = Format.of(pattern, args)

/** %d %s %x %X %f %c %% with flags, width and precision. Rounds halves up on the shortest decimal form of the number, as Java does. */
internal object Format {
    private val SPEC = Regex("%([-0,+ ]*)(\\d+)?(?:\\.(\\d+))?([dsSxXfcb%])")

    fun of(pattern: String, args: Array<out Any?>): String {
        var next = 0
        return SPEC.replace(pattern) { m ->
            val flags = m.groupValues[1]; val width = m.groupValues[2].toIntOrNull() ?: 0; val digits = m.groupValues[3].toIntOrNull()
            val kind = m.groupValues[4][0]
            if (kind == '%') return@replace "%"
            val a = args[next++]
            var t = when (kind) {
                'd' -> a?.toString()?.let { if (',' in flags) grouped(it) else it } ?: "null"
                'x', 'X' -> when (a) {
                    is Byte -> a.toUByte().toString(16); is Short -> a.toUShort().toString(16); is Int -> a.toUInt().toString(16); is Long -> a.toULong().toString(16)
                    is java.math.BigInteger -> a.toString(16); else -> throw IllegalArgumentException("%$kind for $a")
                }.let { if (kind == 'X') it.uppercase() else it }
                'f' -> decimal(a, digits ?: 6).let { if (',' in flags) grouped(it) else it }
                'S' -> a.toString().uppercase()
                else -> a.toString().let { if (digits != null && kind == 's') it.take(digits) else it }
            }
            if ((kind == 'd' || kind == 'f') && !t.startsWith("-")) { if ('+' in flags) t = "+$t" else if (' ' in flags) t = " $t" }
            when {
                t.length >= width -> t
                '-' in flags -> t.padEnd(width)
                '0' in flags -> { val sign = if (t[0] == '-' || t[0] == '+') t.substring(0, 1) else ""; sign + t.substring(sign.length).padStart(width - sign.length, '0') }
                else -> t.padStart(width)
            }
        }
    }

    private fun decimal(a: Any?, digits: Int): String {
        if (a is BigDecimal) { val t = a.setScale(digits, RoundingMode.HALF_UP).toPlainString(); return if (a.signum() < 0 && !t.startsWith("-")) "-$t" else t }   // Java writes -0.00 too
        val d = (a as Number).toDouble()
        if (d.isNaN()) return "NaN"
        if (d.isInfinite()) return if (d > 0) "Infinity" else "-Infinity"
        val t = BigDecimal(if (a is Float) a.toString() else d.toString()).setScale(digits, RoundingMode.HALF_UP).toPlainString()
        return if ((d < 0 || d == 0.0 && 1 / d < 0) && !t.startsWith("-")) "-$t" else t
    }

    fun grouped(t: String, by: Char = ','): String {
        val sign = if (t.startsWith("-")) "-" else ""; val rest = t.removePrefix("-")
        val whole = rest.substringBefore('.'); val part = if ('.' in rest) "." + rest.substringAfter('.') else ""
        return sign + whole.reversed().chunked(3).joinToString(by.toString()).reversed() + part
    }
}

val Any.javaClass: JavaClass get() = JavaClass(this::class.simpleName ?: "Object")
class JavaClass internal constructor(val simpleName: String)

/** Inline, so a screen may draw inside. */
@OptIn(kotlin.contracts.ExperimentalContracts::class)
inline fun <T> synchronized(lock: Any, work: () -> T): T {
    kotlin.contracts.contract { callsInPlace(work, kotlin.contracts.InvocationKind.EXACTLY_ONCE) }
    Monitor.lock(); try { return work() } finally { Monitor.unlock() }
}
/** One lock for all: the app uses it for a few short reads and writes only. It can be entered again by the same thread. */
object Monitor { private val l = platform.Foundation.NSRecursiveLock(); fun lock() = l.lock(); fun unlock() = l.unlock() }

// What Kotlin adds to Java's numbers and lists only on Java
fun String.toBigDecimal() = BigDecimal(this)
fun String.toBigDecimalOrNull(): BigDecimal? = try { BigDecimal(this) } catch (e: NumberFormatException) { null }
fun String.toBigIntegerOrNull(): java.math.BigInteger? = try { java.math.BigInteger(this) } catch (e: NumberFormatException) { null }
fun Int.toBigDecimal() = BigDecimal(this)
fun Long.toBigDecimal() = BigDecimal(this)
fun Double.toBigDecimal() = BigDecimal(toString())
operator fun BigDecimal.plus(o: BigDecimal) = add(o)
operator fun BigDecimal.minus(o: BigDecimal) = subtract(o)
operator fun BigDecimal.times(o: BigDecimal) = multiply(o)
operator fun BigDecimal.div(o: BigDecimal) = divide(o, RoundingMode.HALF_EVEN)
operator fun BigDecimal.unaryMinus() = negate()
operator fun java.math.BigInteger.plus(o: java.math.BigInteger) = add(o)
operator fun java.math.BigInteger.minus(o: java.math.BigInteger) = subtract(o)
operator fun java.math.BigInteger.times(o: java.math.BigInteger) = multiply(o)

/** Each element on its own thread, the answers in the order of the list. */
fun <T> List<T>.parallelStream() = Parallel(this)
class Parallel<T>(private val of: List<T>) {
    fun <R> map(work: (T) -> R): List<R> = kotlinx.coroutines.runBlocking {
        of.map { x -> async(kotlinx.coroutines.Dispatchers.IO) { work(x) } }.map { it.await() }
    }
}

/** Java lets the app read from "no stream" and fail there; so does this. */
fun java.io.InputStream?.readBytes(): ByteArray = (this ?: throw java.io.IOException("no answer")).readBytes()

class Thread(private val work: () -> Unit) { fun start() = platform.darwin.dispatch_async(platform.darwin.dispatch_get_global_queue(0, 0u)) { work() } }

class ClassFiles { fun getResourceAsStream(name: String): java.io.InputStream? = runCatching { java.io.ByteArrayInputStream(android.content.Bundled(name.removePrefix("/")).bytes()) }.getOrNull() }
val kotlin.reflect.KClass<*>.java get() = ClassFiles()

fun <K, V : Any> MutableMap<K, V>.putIfAbsent(k: K, v: V): V? = this[k] ?: run { put(k, v); null }
fun <K : Comparable<K>, V> Map<K, V>.toSortedMap(): Map<K, V> = entries.sortedBy { it.key }.associateTo(LinkedHashMap()) { it.key to it.value }
fun <K : Comparable<K>, V> sortedMapOf(): MutableMap<K, V> = SortedMap()
/** Small maps only: sorted when it is read. */
private class SortedMap<K : Comparable<K>, V>(private val m: LinkedHashMap<K, V> = LinkedHashMap()) : MutableMap<K, V> by m {
    private fun sort() { val e = m.entries.sortedBy { it.key }.map { it.key to it.value }; m.clear(); e.forEach { (k, v) -> m[k] = v } }
    override fun put(key: K, value: V): V? { val old = m.put(key, value); if (old == null) sort(); return old }
    override fun putAll(from: Map<out K, V>) { m.putAll(from); sort() }
}
/** Java's way of mixing, so the numbers of a secure generator are used one for each place. */
fun <T> Iterable<T>.shuffled(random: java.util.Random): List<T> = toMutableList().also { l -> for (i in l.size - 1 downTo 1) { val j = random.nextInt(i + 1); val x = l[i]; l[i] = l[j]; l[j] = x } }
