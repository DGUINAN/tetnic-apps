package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.ServerSocket
import kotlin.concurrent.thread

class LiveFeedTest {
    private val first = """{"names":{"live/tokens_out":"token","cpu/load_average_1m":"load"},"past":[{"at":100,"values":{"live/tokens_out":5}},{"at":101,"values":{"live/tokens_out":7,"cpu/load_average_1m":0.5}}]}"""

    @Test fun theFirstEventFillsTheGraphAndTheNextAddsASecond() {
        val f = LiveFeed().after(first).after("""{"at":102,"values":{"live/tokens_out":0}}""")
        assertEquals(102_000L, f.last)
        assertEquals(listOf<Pair<Long, Double?>>(100_000L to 5.0, 101_000L to 7.0, 102_000L to 0.0), f.points("live/tokens_out"))
        assertEquals("token", f.units["live/tokens_out"])
    }
    @Test fun whatWasNotMeasuredIsAHoleAndNotZero() = assertEquals(listOf(null, 0.5), LiveFeed().after(first).points("cpu/load_average_1m").map { it.second })
    @Test fun theMachineIsMeasuredEveryOtherSecondAndItsLineIsWhole() {
        var f = LiveFeed(); for (t in 100..107) f = f.after(if (t % 2 == 0 && t != 104) """{"at":$t,"values":{"a":$t}}""" else """{"at":$t,"values":{}}""")
        assertEquals("only the value that is missing at 104 makes a hole", listOf(100.0, 100.0, 102.0, 102.0, null, null, 106.0, 106.0), f.points("a").map { it.second })
    }
    @Test fun onlyTwoMinutesAreKept() {
        var f = LiveFeed(); for (t in 1..300) f = f.after("""{"at":$t,"values":{"a":$t}}""")
        assertEquals(120, f.points("a").size); assertEquals(181.0, f.points("a").first().second!!, 0.0)
    }
    @Test fun aNewFirstEventFillsTheGapAndRepeatsNothing() {
        val f = LiveFeed().after("""{"at":100,"values":{"a":1}}""").after("""{"names":{"a":"x"},"past":[{"at":100,"values":{"a":1}},{"at":101,"values":{"a":2}},{"at":102,"values":{"a":3}}]}""")
        assertEquals(listOf(1.0, 2.0, 3.0), f.points("a").map { it.second })
    }
    @Test fun whatCannotBeReadChangesNothing() { val f = LiveFeed().after(first); for (x in listOf("", "[DONE]", "{", "{}", """{"at":"x"}""")) assertSame(x, f, f.after(x)) }
    @Test fun onlyDataLinesCount() { assertNull(LiveFeed.data(": still here")); assertNull(LiveFeed.data("")); assertNull(LiveFeed.data("event: x")); assertEquals("{}", LiveFeed.data("data: {}")) }

    /** One answer of a tetnic, as bytes; [hold] keeps the line open afterwards. */
    private fun tetnic(answer: String, hold: Boolean = false, use: (String) -> Unit) = ServerSocket(0).use { s ->
        thread(isDaemon = true) { runCatching { s.accept().use { c ->
            val r = c.getInputStream().bufferedReader(); while (!r.readLine().isNullOrEmpty()) Unit
            c.getOutputStream().apply { write(answer.toByteArray()); flush() }; if (hold) Thread.sleep(20_000)
        } } }
        use("http://127.0.0.1:${s.localPort}")
    }
    private val ok = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n"

    @Test fun eventsComeOneByOneFromTheLine() = tetnic("$ok: hello\n\ndata: $first\n\ndata: {\"at\":102,\"values\":{}}\n\n") { url ->
        val told = mutableListOf<String>(); assertTrue(AdminClient(url, "k").watch({}, { told += it })); assertEquals(2, told.size); assertEquals(first, told[0])
    }
    @Test fun anOlderTetnicHasNoStream() = tetnic("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n") { url -> assertFalse(AdminClient(url, "k").watch({}, {})) }
    @Test fun withoutTheRightItSaysSo() = tetnic("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n") { url ->
        assertEquals(403, runCatching { AdminClient(url, "k").watch({}, {}) }.exceptionOrNull().let { (it as AdminClient.Refused).status })
    }
    @Test(timeout = 10_000) fun closingTheLineEndsAReadThatWaits() = tetnic("${ok}data: $first\n\n", hold = true) { url ->
        var line: HttpURLConnection? = null
        runCatching { AdminClient(url, "k").watch({ line = it }) { thread { Thread.sleep(300); line!!.disconnect() } } }
    }
}
