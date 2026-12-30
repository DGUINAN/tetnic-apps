package io.vogsphere.tetnic.wallet.wallet

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * The request bodies, recorded on the wire.
 *
 * `deep_thinking` rides on the **first** round of a question and on no later one: a tool round carries tool results,
 * and asking the tetnic to open the minds again for the same question would open them twice (Claude, 2026-12-20, and
 * the condition he set for the merge). A unit test that calls the client with a fake cannot see the body, so this
 * opens a real socket on a loopback port, speaks just enough HTTP to answer the client, and reads what it sent.
 */
class ChatClientDeepThinkingTest
{
    private val bodies = java.util.Collections.synchronizedList(mutableListOf<String>())
    private var round = 0
    private val listening = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
    private val port = listening.localPort
    @Volatile private var open = true

    init {
        Thread {
            while (open) {
                val s = try { listening.accept() } catch (e: Exception) { return@Thread }
                Thread { serve(s) }.start()
            }
        }.start()
    }

    /**
     * Answer first, then read the body. Measured on this JDK (2026-12-20, a probe outside the test): a buffered
     * `HttpURLConnection` POST sends its headers, waits for the response, and writes the body only as the response
     * is read — a server that waits for the body before answering deadlocks and the client's read times out. So the
     * fake answers the round, then reads what was posted and records it.
     */
    private fun serve(s: Socket) {
        s.use {
            val input = it.getInputStream()
            val head = ByteArrayOutputStream()
            var b = input.read()
            while (b >= 0 && !(head.size() > 4 && head.toByteArray().toString(Charsets.ISO_8859_1).endsWith("\r\n\r\n"))) {
                head.write(b); b = input.read()
            }
            val headers = head.toByteArray().toString(Charsets.ISO_8859_1)
            val length = Regex("Content-Length: (\\d+)", RegexOption.IGNORE_CASE).find(headers)?.groupValues?.get(1)?.toInt() ?: 0

            val sse = if (round++ == 0) toolCallSse() else plainSse()
            val payload = sse.toByteArray(StandardCharsets.UTF_8)
            val out = it.getOutputStream()
            out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nContent-Length: ${payload.size}\r\n\r\n"
                    .toByteArray(StandardCharsets.UTF_8))
            out.write(payload); out.flush()

            it.soTimeout = 4_000
            val bodyBytes = ByteArray(length)
            var read = 0
            while (read < length) { val n = try { input.read(bodyBytes, read, length - read) } catch (e: Exception) { -1 }
                if (n < 0) break; read += n }
            bodies.add(String(bodyBytes, 0, read, StandardCharsets.UTF_8))
        }
    }

    @After fun close() { open = false; listening.close() }

    private fun chunk(o: String) = "data: $o\n\n"
    private fun plainSse() = chunk("""{"choices":[{"delta":{"content":"done"},"finish_reason":"stop"}]}""") + "data: [DONE]\n\n"
    private fun toolCallSse() = chunk(
            """{"choices":[{"delta":{"content":"using a tool","tool_calls":[{"index":0,"id":"call_1","function":{"name":"app_ping","arguments":"{}"}}]},"finish_reason":"tool_calls"}]}""") +
            "data: [DONE]\n\n"

    private val ping = AppToolExecutor { _, _ -> ToolOutcome("pong") }

    /** The fake records each body after it has answered, so the test waits for them (up to 5 s). */
    private fun awaitBodies(n: Int) {
        val deadline = System.currentTimeMillis() + 5_000
        while (bodies.size < n && System.currentTimeMillis() < deadline) Thread.sleep(20)
    }

    @Test fun theFieldRidesOnTheFirstRoundOnly()
    {
        val client = ChatClient("http://127.0.0.1:$port", "token", 3_000, 3_000)
        val answer = client.streamChatTools(
                model = "garkbit",
                history = listOf(ChatMsg("user", "think about this")),
                onToken = { },
                executor = ping,
                deepThinking = true)

        awaitBodies(2)
        assertEquals("the loop ran two rounds", 2, bodies.size)
        assertTrue("round 1 carries the field: " + bodies[0], bodies[0].contains("\"deep_thinking\":true"))
        assertFalse("round 2 must not open the minds again: " + bodies[1], bodies[1].contains("deep_thinking"))
        assertTrue("the answer is the streamed text", answer.contains("using a tool") && answer.contains("done"))
    }

    @Test fun withoutTheSwitchTheFieldIsAbsent()
    {
        val client = ChatClient("http://127.0.0.1:$port", "token", 3_000, 3_000)
        client.streamChatTools("garkbit", listOf(ChatMsg("user", "plain")), { }, ping)
        awaitBodies(1)
        assertTrue("no deep thinking asked, none sent: " + bodies, bodies.isNotEmpty() && bodies.none { it.contains("deep_thinking") })
    }
}
