@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
package java.io

import java.lang.Charset
import java.lang.Charsets
import kotlinx.cinterop.*
import platform.Foundation.*
import platform.posix.memcpy

open class IOException(message: String? = null, cause: Throwable? = null) : Exception(message, cause) { constructor(cause: Throwable) : this(cause.toString(), cause) }
class EOFException(message: String? = null) : IOException(message)

abstract class InputStream : AutoCloseable {
    /** Waits until something is there. -1 at the end. */
    abstract fun read(into: ByteArray, at: Int, n: Int): Int
    fun read(into: ByteArray) = read(into, 0, into.size)
    fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 0xFF }
    fun readBytes(): ByteArray { val out = ByteArrayOutputStream(); val b = ByteArray(16_384); while (true) { val n = read(b); if (n < 0) return out.toByteArray(); out.write(b, 0, n) } }
    fun bufferedReader(c: Charset = Charsets.UTF_8) = BufferedReader(InputStreamReader(this, c))
    override fun close() {}
}
class ByteArrayInputStream(private val b: ByteArray) : InputStream() {
    private var i = 0
    override fun read(into: ByteArray, at: Int, n: Int): Int { if (i >= b.size) return -1; val k = minOf(n, b.size - i); b.copyInto(into, at, i, i + k); i += k; return k }
}
abstract class OutputStream : AutoCloseable {
    abstract fun write(b: ByteArray, at: Int, n: Int)
    fun write(b: ByteArray) = write(b, 0, b.size)
    fun write(v: Int) = write(byteArrayOf(v.toByte()), 0, 1)
    open fun flush() {}
    override fun close() {}
}
class ByteArrayOutputStream(size: Int = 1024) : OutputStream() {
    private var b = ByteArray(maxOf(size, 16)); private var n = 0
    override fun write(b: ByteArray, at: Int, n: Int) { if (this.n + n > this.b.size) this.b = this.b.copyOf(maxOf(this.b.size * 2, this.n + n)); b.copyInto(this.b, this.n, at, at + n); this.n += n }
    fun toByteArray() = b.copyOf(n)
    fun size() = n
}

class InputStreamReader(internal val from: InputStream, internal val charset: Charset = Charsets.UTF_8)
class BufferedReader(private val r: InputStreamReader) : AutoCloseable {
    private val b = ByteArray(8192); private var i = 0; private var n = 0
    private fun more(): Boolean { if (i < n) return true; n = r.from.read(b); i = 0; return n > 0 }
    /** A line without its end (\n, \r\n), null at the end. Whole characters only, because it is read as bytes until the \n. */
    fun readLine(): String? {
        if (!more()) return null
        val out = ByteArrayOutputStream()
        while (more()) { val from = i; while (i < n && b[i] != 10.toByte()) i++; out.write(b, from, i - from); if (i < n) { i++; break } }
        return java.lang.String(out.toByteArray(), r.charset).removeSuffix("\r")
    }
    fun <T> useLines(work: (Sequence<String>) -> T): T = use { work(generateSequence { readLine() }) }
    fun readText(): String { val out = ByteArrayOutputStream(); while (more()) { out.write(b, i, n - i); i = n }; return java.lang.String(out.toByteArray(), r.charset) }
    override fun close() = r.from.close()
}

fun NSData.toBytes(): ByteArray = ByteArray(length.toInt()).also { a -> if (a.isNotEmpty()) a.usePinned { memcpy(it.addressOf(0), bytes, length) } }
fun ByteArray.toNSData(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

class File(val path: String) {
    constructor(dir: File, name: String) : this(dir.path + "/" + name)
    val name get() = path.substringAfterLast('/')
    fun exists() = NSFileManager.defaultManager.fileExistsAtPath(path)
    fun delete() = NSFileManager.defaultManager.removeItemAtPath(path, null)
    fun mkdirs() = NSFileManager.defaultManager.createDirectoryAtPath(path, true, null, null)
    fun length(): Long = if (exists()) readBytes().size.toLong() else 0
    fun readBytes(): ByteArray = NSData.dataWithContentsOfFile(path)?.toBytes() ?: throw IOException("$name cannot be read")
    /** Whole or not at all, and only readable while the phone is unlocked. */
    fun writeBytes(b: ByteArray) { if (!b.toNSData().writeToFile(path, NSDataWritingAtomic or NSDataWritingFileProtectionComplete, null)) throw IOException("$name cannot be written") }
    fun readText() = readBytes().decodeToString()
    fun writeText(t: String) = writeBytes(t.encodeToByteArray())
    override fun toString() = path
}
