package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * HTTP client for the tetnic's OpenAI-compatible /v1/chat/completions endpoint.
 * Streams SSE responses. Requires Authorization: Bearer <token>.
 *
 * Tool calling (mobile-app design §1): [streamChatTools] offers the app's own tools with the request,
 * accumulates the streamed `delta.tool_calls` fragments into complete calls, and while the answer ends with
 * `finish_reason: "tool_calls"` runs the app tools through the [executor], appends the assistant message
 * (with its tool_calls) and the tool results (role "tool") to the conversation, and sends again — at most
 * [ChatToolLoop.MAX_ROUNDS] rounds for one question. The tetnic runs its own method calls inside the
 * completion (the tetnic) and never sends them here; a call this app cannot run is answered by the
 * executor, so the conversation stays well formed and the model can repair it.
 */
class ChatClient(
    private val base: String,
    private val token: String,
    private val timeoutMs: Int = 30_000,
    // Streaming needs a longer read timeout than /v1/models: time-to-first-token on a long prompt can
    // exceed 30 s (measured 2026-12-14: an 83k-token prompt took 43 s). Claude review #2 item 2.
    private val streamReadTimeoutMs: Int = 600_000,
) {
    /** Fetch the list of model ids from GET /v1/models. */
    fun models(): List<String> {
        val conn = URL("$base/v1/models").openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        if (token.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $token")
        // Read the response code first so a non-2xx surfaces the SERVER's message (its error body) instead
        // of a bare "HTTP status 403 for URL ..." from inputStream. Prax, 2026-12-15: "a user staring at
        // '403' learns nothing and a user reading 'this route is not served over the public internet' knows
        // exactly what to do." Mirrors the streamChat error path below.
        val status = conn.responseCode
        if (status !in 200..299) {
            val err = conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            throw ChatException(status, err)
        }
        val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        val json = JSONObject(body)
        val data = json.optJSONArray("data") ?: return emptyList()
        return (0 until data.length()).map { i -> data.getJSONObject(i).optString("id", "") }.filter { it.isNotBlank() }
    }

    /**
     * Stream a chat completion, text only (no app tools offered). Calls [onToken] with each content delta
     * as it arrives. Returns the full assistant message content.
     */
    fun streamChat(model: String, messages: List<Pair<String, String>>, onToken: (String) -> Unit): String =
        streamChatTools(model, messages.map { (role, content) -> ChatMsg(role, content) }, onToken, null)

    /**
     * The same answer, thought out by several minds at once: the request field `deep_thinking` (Claude, 2026-12-20 —
     * the field, not the `!deep_thinking` command, because a button is not a person typing). The tetnic opens the
     * minds; the page for them is `Dest.DeepThink`, and it reads the progress from `/user/api/deepthink/live`.
     */
    fun streamChatDeepThinking(
        model: String,
        messages: List<Pair<String, String>>,
        onToken: (String) -> Unit,
    ): String = streamChatTools(
        model, messages.map { (role, content) -> ChatMsg(role, content) }, onToken, null, deepThinking = true)

    /**
     * Stream a chat completion with the app's tools offered, and run the tool loop for one question: while
     * the answer ends with `finish_reason: "tool_calls"`, [executor] runs the app tools, their results join
     * the conversation, and the request goes again — at most [ChatToolLoop.MAX_ROUNDS] rounds, then stop.
     * Calls [onToken] with every content delta of every round. Returns the assistant's full text across
     * all rounds.
     */
    fun streamChatTools(
        model: String,
        history: List<ChatMsg>,
        onToken: (String) -> Unit,
        executor: AppToolExecutor?,
        deepThinking: Boolean = false,
    ): String {
        // The app's tool definitions ride with the request; the tetnic's door offers them to the model
        // alongside its own methods (the tetnic).
        val defs = if (executor != null) AppTools.definitions() else null
        if (executor == null) {
            // Text only: no app tools are offered, so nothing can be run here. A tool ending on a
            // completion that offered no tools is the model calling a tool that was never offered —
            // sending again cannot satisfy it, so the answer is what it is (the old streamChat behaviour).
            return streamOnce(model, history, null, onToken, deepThinking).content
        }
        // Deep thinking rides on the FIRST round of the question only: a later round carries tool results, and
        // sending it again would open the minds a second time for one question (Claude, 2026-12-20).
        var firstRound = true
        return ChatToolLoop.run(
            history = history,
            onToken = onToken,
            round = { msgs, tok ->
                val deep = firstRound && deepThinking
                firstRound = false
                streamOnce(model, msgs, defs, tok, deep)
            },
            execute = { call ->
                val outcome = executor?.execute(call.name, call.arguments)
                outcome?.result ?: "Not run: no app tool runner on this device."
            },
        )
    }

    /**
     * One POST /v1/chat/completions round: stream the SSE answer, folding content deltas into [onToken] and
     * `delta.tool_calls` fragments into complete [ToolCallSpec]s, and remembering the finish reason.
     * Malformed SSE lines are skipped, never thrown — a half-read event must not kill the answer.
     */
    private fun streamOnce(
        model: String,
        messages: List<ChatMsg>,
        tools: JSONArray?,
        onToken: (String) -> Unit,
        deepThinking: Boolean = false,
    ): ChatToolLoop.Round {
        val body = JSONObject().apply {
            put("model", model)
            put("stream", true)
            val msgArr = JSONArray()
            messages.forEach { msgArr.put(it.toWire()) }
            put("messages", msgArr)
            if (tools != null && tools.length() > 0) put("tools", tools)
            // The field the tetnic answers with several minds; absent means one mind, as today.
            if (deepThinking) put("deep_thinking", true)
        }
        val conn = URL("$base/v1/chat/completions").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = timeoutMs
        conn.readTimeout = streamReadTimeoutMs
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Accept", "text/event-stream")
        if (token.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $token")
        conn.doOutput = true
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val status = conn.responseCode
        if (status !in 200..299) {
            val err = conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            throw ChatException(status, err)
        }
        val full = StringBuilder()
        val calls = ToolCallAccumulator()
        var finish: String? = null
        BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                if (line!!.startsWith("data: ")) {
                    val data = line!!.substring(6).trim()
                    if (data == "[DONE]") break
                    val fr = consumeData(data, full, calls, onToken)
                    if (fr != null) finish = fr
                }
            }
        }
        conn.disconnect()
        return ChatToolLoop.Round(full.toString(), calls.calls(), finish)
    }

    class ChatException(val status: Int, val body: String) : Exception("HTTP $status: $body")
}

/**
 * Consume one SSE `data:` payload into the running answer, returning the finish_reason when the event
 * carries one and null otherwise. Extracted from [ChatClient.streamOnce] so a recorded stream can be
 * tested without a network (Claude, 2026-12-16).
 */
internal fun consumeData(
    data: String,
    full: StringBuilder,
    calls: ToolCallAccumulator,
    onToken: (String) -> Unit,
): String? {
    try {
        val json = JSONObject(data)
        val choices = json.optJSONArray("choices")
        // The usage chunk (when asked) and the tetnic.provenance event payload have no choices; both are
        // skipped by this guard, as malformed lines are below.
        if (choices == null || choices.length() == 0) return null
        val choice = choices.getJSONObject(0)
        val delta = choice.optJSONObject("delta")
        if (delta != null) {
            // org.json's optString returns the TEXT "null" for a JSON null on Android, and endpoints send
            // "content": null right alongside tool_calls — treat null as empty so "null" never reaches the chat.
            val content = if (delta.isNull("content")) "" else delta.optString("content", "")
            if (content.isNotEmpty()) {
                full.append(content)
                onToken(content)
            }
            if (delta.has("tool_calls")) calls.feed(delta.optJSONArray("tool_calls"))
        }
        val fr = choice.opt("finish_reason")
        return if (fr is String && fr.isNotEmpty()) fr else null
    } catch (_: Exception) {
        return null // skip malformed SSE lines
    }
}

/**
 * Runs one app tool call locally and answers what the model gets: "shown", or what was wrong so it can
 * repair the call (design §1). The app's tools can only show — they read nothing from the phone and start
 * nothing — so an implementation never touches anything but the screen.
 */
fun interface AppToolExecutor {
    fun execute(name: String, arguments: String): ToolOutcome
}