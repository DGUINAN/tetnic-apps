package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject

/**
 * One method's use of this token, exactly as the `/user/self.json` `methods` list reports it
 * (Claude, usage-1216, branch `claude/info-methods-1216`). `calls`/`failed`/`millis`/`bytes` are over the
 * 24-hour axis (same axis as [TokenUsage.hours]); `total` is all time. New method names arrive with the
 * pipeline-207 cutover (`tetnic_memory_search`, `user_token_usage`, `admin_...`); older builds report the
 * `towel_` names. Match on the name the server sends, never on a hardcoded prefix.
 */
data class MethodUsage(
    val name: String,
    val calls: Long,
    val failed: Long,
    val millis: Long,
    val bytes: Long,
    val total: Long,
    val hours: List<Long>,
)

/**
 * A tetnic token's own usage record, as `GET /user/self.json` returns it. Field names are pinned to the
 * answer measured live on 2026-12-15 (label, subject, name, hours, series, thisHour, allTime) — do not
 * invent a field here; ask Claude if one is missing.
 *
 * `series` carries seven meters (tokens_in, tokens_out, cached, calls, bytes_in, bytes_out, millis); the
 * app graphs tokens in/out and calls, so only those three are parsed. `methods` is empty when the tetnic
 * is on a build without the field (the graphs still show, the list does not).
 */
data class TokenUsage(
    val label: String,
    val name: String,
    val subject: String,
    val hours: List<String>,
    val tokensIn: List<Long>,
    val tokensOut: List<Long>,
    val calls: List<Long>,
    val thisHour: Map<String, Long>,
    val allTime: Map<String, Long>,
    val methods: List<MethodUsage>,
    val speeds: List<Speed> = emptyList(),
)

/** How fast a model of the tetnic was in the last day; null where nothing was measured. From build 213. */
data class Speed(val model: String, val read: Double?, val written: Double?, val firstWordMs: Double?)

/**
 * Parsing for the `/user/self.json` answer. Mirrors [PlaygroundJson]'s idiom: `opt*` with defaults, so a
 * missing field degrades to an empty list or zero instead of throwing. A tetnic without `methods` parses
 * to an empty method list.
 */
object UsageJson {
    /** Several keys of one person as one: hour by hour, over the hours of the newest. */
    fun sum(all: List<TokenUsage>): TokenUsage? {
        val first = all.maxByOrNull { it.hours.lastOrNull() ?: "" } ?: return null
        fun add(of: (TokenUsage) -> List<Long>): List<Long> {
            val by = HashMap<String, Long>()
            all.forEach { u -> u.hours.forEachIndexed { i, h -> by[h] = (by[h] ?: 0L) + (of(u).getOrNull(i) ?: 0L) } }
            return first.hours.map { by[it] ?: 0L }
        }
        return first.copy(tokensIn = add { it.tokensIn }, tokensOut = add { it.tokensOut }, calls = add { it.calls })
    }

    fun parse(json: String): TokenUsage {
        val o = JSONObject(json)
        val series = o.optJSONObject("series") ?: JSONObject()
        val methods = o.optJSONArray("methods") ?: JSONArray()
        return TokenUsage(
            label = o.optString("label", ""),
            name = o.optString("name", ""),
            subject = o.optString("subject", ""),
            hours = stringList(o.optJSONArray("hours")),
            tokensIn = longList(series.optJSONArray("tokens_in")),
            tokensOut = longList(series.optJSONArray("tokens_out")),
            calls = longList(series.optJSONArray("calls")),
            thisHour = longMap(o.optJSONObject("thisHour")),
            allTime = longMap(o.optJSONObject("allTime")),
            methods = (0 until methods.length()).map { i -> method(methods.getJSONObject(i)) },
            speeds = speeds(o.optJSONArray("speeds")),
        )
    }

    fun speeds(a: JSONArray?): List<Speed> = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.map {
        fun n(k: String) = it.optDouble(k).takeIf { d -> !d.isNaN() }
        Speed(it.optString("model"), n("read_per_second"), n("written_per_second"), n("first_word_ms"))
    }.filter { it.read != null || it.written != null }

    private fun method(o: JSONObject): MethodUsage = MethodUsage(
        name = o.optString("name", ""),
        calls = o.optLong("calls"),
        failed = o.optLong("failed"),
        millis = o.optLong("millis"),
        bytes = o.optLong("bytes"),
        total = o.optLong("total"),
        hours = longList(o.optJSONArray("hours")),
    )

    private fun stringList(a: JSONArray?): List<String> =
        a?.let { arr -> (0 until arr.length()).map { i -> arr.getString(i) } } ?: emptyList()

    private fun longList(a: JSONArray?): List<Long> =
        a?.let { arr -> (0 until arr.length()).map { i -> arr.optLong(i) } } ?: emptyList()

    private fun longMap(o: JSONObject?): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        o?.let { obj ->
            val it = obj.keys()
            while (it.hasNext()) { val k = it.next(); out[k] = obj.optLong(k) }
        }
        return out
    }
}