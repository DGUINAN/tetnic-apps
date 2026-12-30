package io.vogsphere.tetnic.wallet.research

import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.ChatClient
import io.vogsphere.tetnic.wallet.wallet.ToolCallAccumulator
import io.vogsphere.tetnic.wallet.wallet.consumeData
import org.json.JSONArray
import org.json.JSONObject

/**
 * The Research page's reads, on the routes Claude opened for the phone's key (2026-12-20):
 *
 *   GET /api/tetnic/chain/memory?id=   public, no key
 *   GET /api/tetnic/chain/block?epoch= public, no key
 *   GET /api/decisions                 the phone's bearer key
 *   GET /api/tetnic/deepthink/live     the phone's key; a key sees only its own deep thinking
 *   GET /api/tetnic/deepthink/log?id=  the same
 *   GET /api/tetnic/deepthink/rules    the same, plus "always_for_this_key"
 *   POST /api/tetnic/deepthink/always  on=true|false for this key
 *
 * Blocking on purpose, like every other client in the app: the caller runs it off the UI thread and can cancel it.
 */
class ResearchClient(private val base: String, private val token: String, private val timeoutMs: Int = 12_000)
{
    private fun get(path: String, key: Boolean = true): String
    {
        val c = java.net.URL(base.trimEnd('/') + path).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
        c.setRequestProperty("Accept", "application/json")
        if (key && token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
        try
        {
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code == 401) throw AdminClient.Refused(code, ResearchWire.NEEDS_KEY)
            if (code !in 200..299) throw AdminClient.Refused(code, "The tetnic answered $code for $path")
            return body
        }
        finally { c.disconnect() }
    }

    fun decisions(): List<Decision> = ResearchWire.decisions(get("/api/decisions?limit=200"))

    /** Public: no key. Where a memory was proposed and decided, and its words. */
    fun memoryBody(id: String): String = get("/api/tetnic/chain/memory?id=" + java.net.URLEncoder.encode(id, "UTF-8"), key = false)
    fun blockBody(epoch: Long): String = get("/api/tetnic/chain/block?epoch=$epoch", key = false)
    fun live(): String = get("/api/tetnic/deepthink/live")
    fun models(): List<String> = ChatClient(base.trimEnd('/'), token, timeoutMs).models()

    /** The knobs and the answer of "always for this key". */
    fun rules(): DeepThinkRules = DeepThinkRules.of(get("/api/tetnic/deepthink/rules"))
    fun setAlways(on: Boolean): String = post("/api/tetnic/deepthink/always", "on=$on")
    /** The Improbability runner's telemetry document, passed through by the tetnic. */
    fun improbability(): String = get("/api/tetnic/research/improbability.json", key = false)

    fun log(id: String): String = get("/api/tetnic/deepthink/log?id=" + java.net.URLEncoder.encode(id, "UTF-8"))

    /** One question with everything said before it. [field]: what the request says about deep thinking. */
    fun question(model: String, talk: List<Talk>, field: String) = Question(model, talk, field)

    /** A question on its way. [read] blocks until the answer is complete; [deepId] is there as soon as the minds are apart. */
    inner class Question(private val model: String, private val talk: List<Talk>, private val field: String)
    {
        @Volatile var deepId: String? = null; private set
        /** The tokens of the whole answer, all minds and the lead together, as the tetnic counted them; null until it said so. */
        @Volatile var written: Long? = null; private set
        @Volatile private var line: java.net.HttpURLConnection? = null

        fun read(): String
        {
            val deep = JSONObject("{\"v\":$field}").get("v")
            val body = JSONObject().put("model", model).put("stream", true).put("stream_options", JSONObject().put("include_usage", true)).put("tetnic_tools", deep != false).put("deep_thinking", deep)
                .put("messages", JSONArray().apply { talk.forEach { put(JSONObject().put("role", if (it.mine) "user" else "assistant").put("content", it.text)) } })
            val c = java.net.URL(base.trimEnd('/') + "/v1/chat/completions").openConnection() as java.net.HttpURLConnection
            line = c
            c.requestMethod = "POST"; c.connectTimeout = timeoutMs; c.readTimeout = 0   // the minds may think for an hour; the person has a stop button
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Accept", "text/event-stream")
            if (token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
            c.doOutput = true
            try
            {
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                if (c.responseCode !in 200..299) throw ChatClient.ChatException(c.responseCode, c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty())
                return c.inputStream.bufferedReader().useLines { answer(it) }
            }
            finally { c.disconnect() }
        }

        /** The words of the answer. On the way it notes the name of the deep thinking. */
        internal fun answer(lines: Sequence<String>): String
        {
            val full = StringBuilder(); val calls = ToolCallAccumulator(); var event = ""
            for (l in lines)
            {
                if (l.isEmpty()) { event = ""; continue }
                if (l.startsWith("event:")) { event = l.substring(6).trim(); continue }
                if (!l.startsWith("data:")) continue
                val data = l.substring(5).trim()
                if (data == "[DONE]") break
                if (event == "tetnic.deep_thinking") runCatching { JSONObject(data).optString("id") }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { deepId = it }
                else if (event.isEmpty() || event == "message")
                {
                    if (data.contains("\"usage\"")) runCatching { JSONObject(data).optJSONObject("usage") }.getOrNull()?.let { u ->
                        written = u.optJSONObject("tetnic_metered")?.optLong("completion") ?: u.optLong("completion_tokens") }
                    consumeData(data, full, calls) { }
                }
            }
            return full.toString()
        }

        fun close() { runCatching { line?.disconnect() } }
    }

    private fun post(path: String, form: String): String
    {
        val c = java.net.URL(base.trimEnd('/') + path).openConnection() as java.net.HttpURLConnection
        c.requestMethod = "POST"; c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        if (token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
        c.doOutput = true
        c.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) throw AdminClient.Refused(code, "The tetnic answered $code for $path")
        return body
    }
}

/**
 * The knobs of deep thinking, read from the shape the server answers (Claude, 2026-12-20):
 * `{ "now": {always, minds, depth, minutes, parts[], rules, closing}, "original": {…},
 *    "limits": {minds, depth, minutes}, "always_for_this_key": bool }`.
 * The knobs start at `now.*`; the smallest value is always 1 and the largest is in `limits`.
 * **A limit the tetnic did not answer is a gap: the page says "the tetnic does not say", never an invented default.**
 */
data class DeepThinkRules(
        val minds: IntRange?,
        val depth: IntRange?,
        val minutes: IntRange?,
        val now: Map<String, Any?>,
        val alwaysForThisKey: Boolean?)
{
    companion object
    {
        fun of(body: String): DeepThinkRules
        {
            val j = runCatching { JSONObject(body) }.getOrNull() ?: return DeepThinkRules(null, null, null, emptyMap(), null)
            val now = j.optJSONObject("now")
            val limits = j.optJSONObject("limits")
            fun range(name: String): IntRange?
            {
                val start = if (now?.has(name) == true && !now.isNull(name)) now.optInt(name) else return null
                val max = if (limits?.has(name) == true && !limits.isNull(name)) limits.optInt(name) else return null
                // The smallest value is always 1, per the server; the largest is what it named.
                return if (max >= 1 && start >= 1) 1..max else null
            }
            return DeepThinkRules(
                    minds = range("minds"),
                    depth = range("depth"),
                    minutes = range("minutes"),
                    now = now?.let { o -> o.keys().asSequence().associateWith { o.opt(it) } } ?: emptyMap(),
                    alwaysForThisKey = if (j.has("always_for_this_key") && !j.isNull("always_for_this_key"))
                        j.optBoolean("always_for_this_key") else null)
        }
    }

    /** The knobs' words: a range the tetnic named, or "the tetnic does not say". */
    fun words(): String
    {
        fun r(name: String, range: IntRange?) = "$name: " + (range?.let { "${it.first} to ${it.last}" } ?: "the tetnic does not say")
        return listOf(r("Minds", minds), r("Forks of forks", depth), r("Minutes", minutes)).joinToString(" · ")
    }
}

/** The body field the chat sends: the knobs, or false for one mind. */
fun deepThinkingField(on: Boolean, minds: Int?, depth: Int?, minutes: Int?): String =
        if (!on) "false"
        else JSONObject().apply {
            minds?.let { put("minds", it) }
            depth?.let { put("depth", it) }
            minutes?.let { put("minutes", it) }
        }.toString()
