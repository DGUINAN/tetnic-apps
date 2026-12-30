package io.vogsphere.tetnic.wallet.research

import org.json.JSONObject

/**
 * One mind's full log, from `GET /api/tetnic/deepthink/log?id=` — the shape the server answers (Claude, 2026-12-20):
 * `{id, model, question, started, ended (0 while open), now, rules, minds:[{number, parent, role, state, words,
 * tokens, depth, started, ended, conclusion?, reasons?, sure?, failed?, log:[…]}]}`.
 *
 * **Mind 1 is the one that waits: it is in `/live`, not in `/log`.** A page that looks for it in the log and finds
 * nothing must say so, not draw a zero.
 */
data class LogMind(
        val number: Int,
        val parent: Int,
        val role: String,
        val state: String,
        val words: String,
        val tokens: Long,
        val depth: Int,
        /** Milliseconds, as the server writes them. */
        val started: Long,
        val ended: Long,
        val conclusion: String?,
        /** A text that says why, not a list (Claude, 2026-12-20: the names I sent first were wrong, this is the answer). */
        val reasons: String,
        /** A number 0 to 100, not true/false: the page says "80 % sure". */
        val sure: Int?,
        /** The words of the failure, absent when it did not fail. Its presence is the failure. */
        val failed: String?,
        /** `{kind, at, text}`; kind is thinks, says, call, result or heard. */
        val log: List<LogLine>)
{
    /**
     * How long this mind has been seen thinking, in seconds, rounded up: a mind that thought for 2 ms has thought,
     * and "0 s" reads as if it had not (Claude's rule that a gap is said as a gap, not as a zero).
     * All the times on this wire are milliseconds.
     */
    /** `nowMillis` is milliseconds, the same clock as `started` and `ended`. The caller converts; this does not guess. */
    fun seconds(nowMillis: Long): Long? = when
    {
        started <= 0L -> null
        ended > 0L -> ceilSeconds(ended - started)
        nowMillis > 0L -> ceilSeconds(nowMillis - started)
        else -> null
    }

    private fun ceilSeconds(millis: Long): Long = if (millis <= 0L) 0L else (millis + 999) / 1000

    fun words(): String = "mind $number" + (if (role.isNotBlank()) " · $role" else "") +
            (failed?.let { " · failed: $it" } ?: "") +
            (sure?.let { " · $it % sure" } ?: "") +
            " · ${if (tokens > 0) "$tokens tokens" else "no tokens yet"}"
}

/** One line of a mind's log, with the portal's names for the kinds. */
data class LogLine(val kind: String, val at: Long, val text: String)
{
    fun kindWords(): String = when (kind)
    {
        "thinks" -> "Thinks"
        "says" -> "Says"
        "call" -> "Calls"
        "result" -> "Gets back"
        "heard" -> "Hears from the others"
        else -> kind
    }

    /** Thinks is closed at first; the others open when short. */
    val openByDefault: Boolean get() = kind != "thinks" && text.length <= 240
}

data class DeepThinkLog(
        val id: String,
        val model: String,
        val question: String,
        val started: Long,
        val ended: Long,
        val now: Long,
        val minds: List<LogMind>)
{
    /** The numbers afterwards: time, tokens, tokens per mind. A gap where nothing was measured. */
    fun numbers(): String
    {
        val total = minds.sumOf { it.tokens }
        val seconds = if (ended > 0L && started > 0L) ((ended - started) + 999) / 1000L else null
        return (seconds?.let { "$it s · " } ?: "time not measured · ") +
                "$total tokens · " + (if (minds.isEmpty()) "no minds in the log" else "${total / minds.size} per mind")
    }

    companion object
    {
        fun of(body: String): DeepThinkLog?
        {
            val j = runCatching { JSONObject(body) }.getOrNull() ?: return null
            if (!j.has("id")) return null
            val a = j.optJSONArray("minds")
            val minds = if (a == null) emptyList() else (0 until a.length()).map { i ->
                val m = a.getJSONObject(i)
                fun str(name: String) = if (m.has(name) && !m.isNull(name)) m.optString(name) else null
                val reasons = if (m.has("reasons") && !m.isNull("reasons")) m.optString("reasons") else ""
                val logArray = m.optJSONArray("log")
                val log = if (logArray == null) emptyList() else (0 until logArray.length()).map { i ->
                    val l = logArray.getJSONObject(i)
                    LogLine(l.optString("kind"), l.optLong("at"), l.optString("text"))
                }
                LogMind(
                        number = m.optInt("number"),
                        parent = m.optInt("parent"),
                        role = m.optString("role"),
                        state = m.optString("state"),
                        words = m.optString("words"),
                        tokens = m.optLong("tokens"),
                        depth = m.optInt("depth"),
                        started = m.optLong("started"),
                        ended = m.optLong("ended"),
                        conclusion = str("conclusion"),
                        reasons = reasons,
                        sure = if (m.has("sure") && !m.isNull("sure")) m.optInt("sure") else null,
                        failed = if (m.has("failed") && !m.isNull("failed")) m.optString("failed") else null,
                        log = log)
            }
            return DeepThinkLog(
                    id = j.optString("id"),
                    model = j.optString("model"),
                    question = j.optString("question"),
                    started = j.optLong("started"),
                    ended = j.optLong("ended"),
                    now = j.optLong("now"),
                    minds = minds)
        }
    }
}

/**
 * The id the chat stream hands over. **Only after `event: tetnic.deep_thinking`, and only an id that begins with
 * `dt-`**: the ordinary chat chunks carry an id too (`chatcmpl-…`), and taking one of those asks the log for a
 * session that never existed (Claude, 2026-12-20).
 */
fun deepThinkingEventId(lines: List<String>): String?
{
    var armed = false
    for (line in lines)
    {
        val t = line.trim()
        if (t.startsWith("event:"))
        {
            armed = t.removePrefix("event:").trim() == "tetnic.deep_thinking"
            continue
        }
        if (!armed || !t.startsWith("data")) continue
        val body = t.removePrefix("data").removePrefix(":").trim()
        if (!body.startsWith("{")) continue
        val id = runCatching { JSONObject(body).optString("id") }.getOrNull()
        if (id != null && id.startsWith("dt-")) return id
    }
    return null
}
