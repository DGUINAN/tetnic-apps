package io.vogsphere.tetnic.wallet.deepthink

import org.json.JSONObject

/**
 * The page for deep thinking: what the tetnic said, and what the app makes of it.
 *
 * The format is `memory/topics/p1r1/deepthink/app-data-2026-12-20.md` (version 1, Claude, 2026-12-20):
 * `GET /user/api/deepthink/live` with the phone's own access key, asked once a second while the page is open, and it
 * answers the sessions of that key and nobody else's.
 *
 * The one rule the whole file is built around: **no invented movement**. A mind's curve is the difference of two
 * answers divided by the time between their `now` — real data. A mind with one answer has no curve, and the page
 * draws none.
 */

/** `waiting` (for a seat or for the others), `thinking`, `method`, `done`, `failed`. Unknown is drawn as thinking. */
enum class MindState { Waiting, Thinking, Method, Done, Failed, Unknown;
    companion object
    {
        fun of(s: String?): MindState = when (s?.lowercase())
        {
            "waiting" -> Waiting
            "thinking" -> Thinking
            "method" -> Method
            "done" -> Done
            "failed" -> Failed
            null -> Unknown
            else -> Thinking        // the note: unknown states are drawn as thinking
        }
    }
}

data class Mind(
        val number: Int,
        val role: String,
        val state: MindState,
        val words: String,
        val tokens: Long,
        val parent: Int)

data class Opening(
        val id: String,
        val model: String,
        val started: Long,
        val open: Boolean,
        val depth: Int,
        val question: String,
        val minds: List<Mind>)

data class DeepThinkLive(
        val now: Long,
        val seatsTotal: Int,
        val seatsFree: Int,
        val openings: List<Opening>,
        /** A tetnic that cannot do it yet says so; the page never pretends. */
        val supported: Boolean = true)

object DeepThinkWire
{
    fun mind(o: JSONObject): Mind = Mind(
            number = o.optInt("number"),
            role = o.optString("role"),
            state = MindState.of(o.optString("state").takeIf { it.isNotBlank() }),
            words = o.optString("words"),
            tokens = o.optLong("tokens"),
            parent = o.optInt("parent"))

    fun opening(o: JSONObject): Opening = Opening(
            id = o.optString("id"),
            model = o.optString("model"),
            started = o.optLong("started"),
            open = o.optBoolean("open", true),
            depth = o.optInt("depth"),
            question = o.optString("question"),
            minds = o.optJSONArray("minds").let { a ->
                if (a == null) emptyList() else (0 until a.length()).map { mind(a.getJSONObject(it)) } })

    /** The answer, as the note describes it. A body that is not the live shape is "not supported", not a crash. */
    fun parse(body: String): DeepThinkLive
    {
        val j = runCatching { JSONObject(body) }.getOrNull()
                ?: return DeepThinkLive(0L, 0, 0, emptyList(), supported = false)
        val seats = j.optJSONObject("seats")
        val openings = j.optJSONArray("openings").let { a ->
            if (a == null) emptyList() else (0 until a.length()).map { opening(a.getJSONObject(it)) } }
        return DeepThinkLive(
                now = j.optLong("now"),
                seatsTotal = seats?.optInt("total") ?: 0,
                seatsFree = seats?.optInt("free") ?: 0,
                openings = openings,
                supported = j.has("openings") || j.has("seats"))
    }
}

/**
 * The curve of one mind: tokens per second, from two answers. `null` when there is nothing to measure — a mind that
 * has answered once, a mind whose tokens did not move, a clock that went backwards. The page draws nothing for a
 * null, and never a line it made up.
 */
fun tokensPerSecond(previous: DeepThinkLive?, latest: DeepThinkLive): Map<String, Double>
{
    if (previous == null) return emptyMap()
    val dtSeconds = (latest.now - previous.now) / 1000.0
    if (dtSeconds <= 0.0) return emptyMap()
    val out = LinkedHashMap<String, Double>()
    for (opening in latest.openings)
    {
        val before = previous.openings.firstOrNull { it.id == opening.id } ?: continue
        for (mind in opening.minds)
        {
            val was = before.minds.firstOrNull { it.number == mind.number } ?: continue
            val dTokens = mind.tokens - was.tokens
            // `tokens only grows` (the note). A fall is a new session, not a negative speed.
            // Keyed by the opening and the mind: two openings (a version that opens versions of its own) both
            // have a mind 1, and one speed would be drawn for both (Claude, 2026-12-20).
            if (dTokens > 0) out[mindKey(opening.id, mind.number)] = dTokens / dtSeconds
        }
    }
    return out
}

/**
 * The last speeds of each mind, newest last, kept while the page is open. A sample is one measurement between two
 * answers; a second with no answer leaves nothing, and the line has a gap there — the page draws the measurements it
 * has and never a smooth line it invented (Claude, 2026-12-20, finding 3).
 */
class SpeedHistory(private val keep: Int = 60)
{
    private val series = LinkedHashMap<String, MutableList<Double>>()

    /** Fold one answer in, measured against the previous one. Returns the speeds of this instant. */
    fun add(previous: DeepThinkLive?, latest: DeepThinkLive): Map<String, Double>
    {
        val now = tokensPerSecond(previous, latest)
        for ((key, v) in now) series.getOrPut(key) { mutableListOf() }.let { l -> l.add(v); if (l.size > keep) l.removeAt(0) }
        return now
    }

    fun history(key: String): List<Double> = series[key] ?: emptyList()
    fun clear() = series.clear()
}

/** The key of one mind: its opening and its number. */
fun mindKey(openingId: String, number: Int): String = "$openingId#$number"

/** The one sentence that explains the page to a person who has never seen it. */
fun explain(live: DeepThinkLive, asked: Boolean = true): String = when
{
    // Only a 404 says the tetnic cannot do it; before the first answer the page says it is asking (Claude, 12-20).
    !live.supported && asked -> "Asking the tetnic…"
    !live.supported -> "This tetnic cannot do deep thinking yet."
    live.openings.isEmpty() -> "Nothing is being thought out now. Ask a question with !deepthink and the minds show here."
    else -> "Each shape is one mind working on your question. It lights up while it writes; the line above is how fast each one writes."
}

/**
 * The wire for the page: `GET /user/api/deepthink/live` with the phone's own access key, asked once a second while
 * the page is open. Blocking on purpose, like the fleet's fetcher: the caller runs it off the UI thread and can
 * cancel it.
 */
class DeepThinkClient(private val base: String, private val token: String, private val timeoutMs: Int = 4_000)
{
    fun live(): DeepThinkLive
    {
        val c = java.net.URL(base.trimEnd('/') + "/user/api/deepthink/live").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
        c.setRequestProperty("Accept", "application/json")
        if (token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
        try
        {
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code == 404) return DeepThinkLive(0L, 0, 0, emptyList(), supported = false)
            if (code !in 200..299) throw java.io.IOException("deepthink/live answered $code")
            return DeepThinkWire.parse(body)
        }
        finally { c.disconnect() }
    }
}
