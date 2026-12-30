@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
package java.net

import java.io.*
import platform.Foundation.*
import platform.darwin.NSObject

open class SocketException(message: String? = null) : IOException(message)
class ConnectException(message: String? = null) : SocketException(message)
class NoRouteToHostException(message: String? = null) : SocketException(message)
class SocketTimeoutException(message: String? = null) : IOException(message)
class UnknownHostException(message: String? = null) : IOException(message)
class MalformedURLException(message: String? = null) : IOException(message)

object URLEncoder {
    fun encode(s: String, charset: String = "UTF-8"): String = buildString {
        for (b in s.encodeToByteArray()) { val c = (b.toInt() and 0xFF).toChar()
            if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in ".-*_") append(c) else if (c == ' ') append('+') else append('%').append((b.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0')) }
    }
    fun encode(s: String, charset: java.lang.Charset) = encode(s)
}
object URLDecoder {
    fun decode(s: String, charset: String = "UTF-8"): String {
        val out = ByteArrayOutputStream(); var i = 0
        while (i < s.length) when (val c = s[i]) {
            '+' -> { out.write(' '.code); i++ }
            '%' -> { out.write(s.substring(i + 1, minOf(i + 3, s.length)).takeIf { it.length == 2 }?.toIntOrNull(16) ?: throw IllegalArgumentException("URLDecoder: Illegal hex characters in escape (%) pattern")); i += 3 }
            else -> { var j = i; while (j < s.length && s[j] != '+' && s[j] != '%') j++; out.write(s.substring(i, j).encodeToByteArray()); i = j }
        }
        return out.toByteArray().decodeToString()
    }
    fun decode(s: String, charset: java.lang.Charset) = decode(s)
}

private val SHAPE = Regex("([A-Za-z][A-Za-z0-9+.-]*):(?://(?:([^/?#@]*)@)?(\\[[^\\]]*]|[^/?#:]*)(?::(\\d*))?)?([^?#]*)(?:\\?([^#]*))?(?:#(.*))?")

class URI(private val text: String) {
    private val m = if (text.any { it <= ' ' }) null else SHAPE.matchEntire(text)
    init { if (m == null && (text.any { it <= ' ' } || ':' in text.substringBefore('/'))) throw IllegalArgumentException("Not an address: $text") }
    private fun g(i: Int) = m?.groups?.get(i)?.value?.ifEmpty { null }
    val scheme get() = g(1)
    val userInfo get() = g(2)
    val host get() = g(3)
    val port get() = g(4)?.toInt() ?: -1
    val path get() = if (m == null) text else m.groupValues[5]
    val rawQuery get() = g(6)
    val query get() = rawQuery?.let { NSString.create(string = it).stringByRemovingPercentEncoding }
    fun toURL() = URL(text)
    override fun toString() = text
}

class URL(private val text: String) {
    private val u = try { URI(text) } catch (e: IllegalArgumentException) { throw MalformedURLException(e.message) }
    init { if (u.scheme == null) throw MalformedURLException("no protocol: $text") }
    val protocol get() = u.scheme!!
    val host get() = u.host.orEmpty()
    val port get() = u.port
    val defaultPort get() = when (protocol) { "https" -> 443; "http" -> 80; else -> -1 }
    val path get() = u.path
    val query get() = u.rawQuery
    fun openConnection() = HttpURLConnection(this)
    override fun toString() = text
}

/**
 * HttpURLConnection over URLSession. The calls wait, as in Java, so they belong on Dispatchers.IO (the app does so already). The body of an
 * answer can be read while it still comes in: chat and live pages need that. No cookies, no cache, no saved passwords.
 */
class HttpURLConnection internal constructor(val url: URL) {
    var requestMethod = "GET"
    var connectTimeout = 0
    var readTimeout = 0
    var doOutput = false
    var doInput = true
    var useCaches = false
    var instanceFollowRedirects = true
    private val asked = LinkedHashMap<String, String>()
    private val body = ByteArrayOutputStream()
    private var line: Line? = null
    private var gone = false

    fun setRequestProperty(k: String, v: String) { asked[k] = v }
    fun setFixedLengthStreamingMode(n: Int) {}
    fun setChunkedStreamingMode(n: Int) {}
    val outputStream: OutputStream get() { if (line != null) throw IOException("The request is already sent"); if (requestMethod == "GET") requestMethod = "POST"; return body }
    fun connect() { sent() }

    private fun sent(): Line {
        if (gone) throw SocketException("Socket closed")
        line?.let { return it }
        val r = NSMutableURLRequest(NSURL.URLWithString(url.toString()) ?: throw MalformedURLException(url.toString()))
        r.setHTTPMethod(requestMethod)
        asked.forEach { (k, v) -> r.setValue(v, forHTTPHeaderField = k) }
        if (body.size() > 0) { r.setHTTPBody(body.toByteArray().toNSData()); if (asked.keys.none { it.equals("Content-Type", true) }) r.setValue("application/x-www-form-urlencoded", forHTTPHeaderField = "Content-Type") }
        r.setTimeoutInterval(listOf(connectTimeout, readTimeout).filter { it > 0 }.maxOrNull()?.div(1000.0) ?: 86_400.0)
        return Line(instanceFollowRedirects).also { line = it; it.start(r) }
    }
    private fun answer(): NSHTTPURLResponse = sent().head(connectTimeout.toLong().let { if (it <= 0 || readTimeout <= 0) 0 else it + readTimeout })

    val responseCode: Int get() = answer().statusCode.toInt()
    val responseMessage: String get() = NSHTTPURLResponse.localizedStringForStatusCode(answer().statusCode)
    val contentType: String? get() = getHeaderField("Content-Type")
    fun getHeaderField(k: String): String? = answer().valueForHTTPHeaderField(k)
    val headerFields: Map<String?, List<String>> get() = answer().allHeaderFields.entries.associate { (k, v) -> k.toString() to cookies(k.toString(), v.toString()) }
    /** URLSession joins several headers of one name with commas. A cookie's date holds one too, so split only before "name=". */
    private fun cookies(k: String, v: String) = if (k.equals("Set-Cookie", true)) v.split(Regex(",\\s*(?=[^;,=\\s]+=)")) else listOf(v)
    val inputStream: InputStream get() { val c = responseCode; if (c >= 400) throw if (c == 404 || c == 410) IOException("$url") else IOException("Server returned HTTP response code: $c for URL: $url"); return line!!.stream(readTimeout.toLong()) }
    val errorStream: InputStream? get() = if (line != null && runCatching { responseCode >= 400 }.getOrDefault(false)) line!!.stream(readTimeout.toLong()) else null
    fun disconnect() { gone = true; line?.stop() }

    companion object { const val HTTP_OK = 200; const val HTTP_UNAUTHORIZED = 401; const val HTTP_FORBIDDEN = 403; const val HTTP_NOT_FOUND = 404 }
}

/** Sentinel for "no more bytes", compared by reference. File-private: a field in the
 *  companion of an `NSObject` subclass is not supported by the Kotlin/Native backend. */
private val END = ByteArray(0)

private class Line(private val follow: Boolean) : NSObject(), NSURLSessionDataDelegateProtocol {
    private val lock = NSCondition()
    private var response: NSHTTPURLResponse? = null
    private val parts = ArrayDeque<ByteArray>()
    private var done = false
    private var failed: IOException? = null
    private var session: NSURLSession? = null

    fun start(r: NSURLRequest) {
        val c = NSURLSessionConfiguration.ephemeralSessionConfiguration
        c.HTTPShouldSetCookies = false; c.HTTPCookieStorage = null; c.URLCredentialStorage = null; c.URLCache = null
        c.requestCachePolicy = NSURLRequestReloadIgnoringLocalCacheData
        session = NSURLSession.sessionWithConfiguration(c, this, null).also { it.dataTaskWithRequest(r).resume() }
    }
    fun stop() { session?.invalidateAndCancel(); told { if (!done) { done = true; failed = SocketException("Socket closed") } } }
    private fun told(work: () -> Unit) { lock.lock(); try { work(); lock.broadcast() } finally { lock.unlock() } }
    private fun <T : Any> waitFor(ms: Long, look: () -> T?): T {
        val until = if (ms <= 0) NSDate.distantFuture else NSDate.dateWithTimeIntervalSinceNow(ms / 1000.0)
        lock.lock()
        try { while (true) { look()?.let { return it }; if (!lock.waitUntilDate(until)) throw SocketTimeoutException("timeout") } } finally { lock.unlock() }
    }

    fun head(ms: Long): NSHTTPURLResponse = waitFor(ms) { response ?: failed?.let { throw it } ?: if (done) throw IOException("No answer") else null }
    fun stream(ms: Long) = object : InputStream() {
        private var now = ByteArray(0); private var i = 0
        override fun read(into: ByteArray, at: Int, n: Int): Int {
            if (n == 0) return 0
            if (i >= now.size) { now = waitFor(ms) { parts.removeFirstOrNull() ?: failed?.let { throw it } ?: if (done) END else null }; i = 0; if (now === END) return -1 }
            val k = minOf(n, now.size - i); now.copyInto(into, at, i, i + k); i += k; return k
        }
        override fun close() = stop()
    }

    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveResponse: NSURLResponse, completionHandler: (NSURLSessionResponseDisposition) -> Unit) {
        told { response = didReceiveResponse as? NSHTTPURLResponse }; completionHandler(NSURLSessionResponseAllow)
    }
    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveData: NSData) { val b = didReceiveData.toBytes(); if (b.isNotEmpty()) told { parts.addLast(b) } }
    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) {
        told { if (!done) { done = true; failed = didCompleteWithError?.let(::ioError) } }; session.finishTasksAndInvalidate()
    }
    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, willPerformHTTPRedirection: NSHTTPURLResponse, newRequest: NSURLRequest, completionHandler: (NSURLRequest?) -> Unit) {
        // Java never follows from https to http or back; the same here
        completionHandler(if (follow && newRequest.URL?.scheme == task.currentRequest?.URL?.scheme) newRequest else null)
    }

    private fun ioError(e: NSError): IOException = when (e.code) {
        NSURLErrorTimedOut -> SocketTimeoutException(e.localizedDescription)
        NSURLErrorCannotFindHost, NSURLErrorDNSLookupFailed -> UnknownHostException(e.localizedDescription)
        NSURLErrorCannotConnectToHost -> ConnectException(e.localizedDescription)
        NSURLErrorNotConnectedToInternet -> NoRouteToHostException(e.localizedDescription)
        NSURLErrorNetworkConnectionLost -> EOFException(e.localizedDescription)
        NSURLErrorCancelled -> SocketException("Socket closed")
        else -> IOException(e.localizedDescription)
    }
}
