package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject

/**
 * What a tetnic tells every second while somebody looks (`/admin/live/stream`). The first event brings the units and the last two
 * minutes, every other one the values of one second. A value that was not measured is missing and stays missing.
 */
class LiveFeed private constructor(val units: Map<String, String>, private val seconds: List<Pair<Long, Map<String, Double>>>) {
    constructor() : this(emptyMap(), emptyList())

    /** The newest second told, in milliseconds; null before the first. */
    val last: Long? get() = seconds.lastOrNull()?.first
    val names: Set<String> get() = seconds.flatMapTo(linkedSetOf()) { it.second.keys }

    /**
     * The values of [name] at times in milliseconds. The machine is measured every other second, so one second without a value has that
     * of the second before; longer without one is null, and a line breaks there.
     */
    fun points(name: String, scale: Double = 1.0): List<Pair<Long, Double?>> = seconds.mapIndexed { i, (t, v) ->
        t to (v[name] ?: seconds.getOrNull(i - 1)?.takeIf { it.first == t - 1000 }?.second?.get(name))?.times(scale)
    }

    /** The feed after one event; unchanged when it cannot be read or repeats a second. */
    fun after(data: String): LiveFeed {
        val o = try { JSONObject(data) } catch (e: org.json.JSONException) { return this }
        val u = o.optJSONObject("names")
        val past = o.optJSONArray("past")
        val told = if (past != null) (0 until past.length()).mapNotNull { one(past.optJSONObject(it)) } else listOfNotNull(one(o))
        // A new first event comes after a broken connection: what is already there stays, the gap is filled from its past.
        val all = (seconds + told).associate { it }.toSortedMap().entries.map { it.key to it.value }
        if (u == null && told.isEmpty()) return this
        return LiveFeed(if (u == null) units else u.keys().asSequence().associateWith { u.optString(it) }, all.filter { it.first > all.last().first - KEEP_MS })
    }

    private fun one(o: JSONObject?): Pair<Long, Map<String, Double>>? {
        val at = (o?.opt("at") as? Number)?.toLong() ?: return null
        val v = o.optJSONObject("values") ?: return null
        return at * 1000 to v.keys().asSequence().mapNotNull { k -> (v.opt(k) as? Number)?.toDouble()?.takeIf { it.isFinite() }?.let { k to it } }.toMap()
    }

    companion object {
        const val KEEP_MS = 120_000L
        /** The text of one line of an event stream; null for comments and everything else. */
        fun data(line: String): String? = if (line.startsWith("data:")) line.substring(5).trim().takeIf { it.isNotEmpty() } else null
    }
}
