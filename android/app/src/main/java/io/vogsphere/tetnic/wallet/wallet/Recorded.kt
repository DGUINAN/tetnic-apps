package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject

/** One line of a recorded graph: what it is called in its graph, and its values at times in milliseconds. */
data class RecordedCurve(val name: String, val points: List<Pair<Long, Double>>)

/** One graph of what a tetnic records: the part of the page it belongs to, its title, its unit as written behind a number. */
data class RecordedGraph(val part: Part, val title: String, val curves: List<RecordedCurve>, val unit: String, val top: Double? = null) {
    enum class Part(val title: String) { Machine("Machine"), Models("Models, every minute"), Exchange("Exchange"), Group("Group") }
}

/** What all members of a consensus group recorded, put together, and who is not in it. */
data class GroupRecorded(val graphs: List<RecordedGraph>, val asked: Int, val answered: Int, val missing: List<Pair<String, String>>)

/**
 * The curves a tetnic records by itself, once a minute, also when nobody looks (`/admin/telemetry/list` and `/admin/telemetry/series`).
 * A value that was not measured is missing, never 0. Pure: names and numbers in, graphs out.
 */
object Recorded {
    /** The names the tetnic has figures for. */
    fun names(json: String): List<String> {
        val t = json.trim()
        val a = if (t.startsWith("[")) JSONArray(t) else JSONObject(t).optJSONArray("curves") ?: JSONObject(t).optJSONArray("series") ?: JSONArray()
        return (0 until a.length()).mapNotNull { i -> (a.optJSONObject(i)?.optString("name") ?: a.optString(i)).takeIf { it.isNotBlank() } }.distinct()
    }

    fun series(json: String): List<ChartSeries> {
        val a = JSONObject(json).optJSONArray("series") ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val s = a.optJSONObject(i) ?: return@mapNotNull null
            val p = s.optJSONArray("points") ?: JSONArray()
            ChartSeries(s.optString("name"), s.optString("unit"), s.optLong("step_seconds"), (0 until p.length()).mapNotNull { j ->
                val pair = p.optJSONArray(j) ?: return@mapNotNull null
                val at = pair.opt(0) as? Number; val v = pair.opt(1) as? Number
                if (at == null || v == null) null else ChartPoint(at.toLong(), v.toDouble())
            })
        }.filter { it.name.isNotBlank() }.distinctBy { it.name }
    }

    /** At most this many models in one graph: more lines than colours cannot be told apart. */
    private const val MODELS = 4

    /** The graphs these curves make, in the order of the page. A curve nobody knows here is left out, a graph without figures too. */
    fun graphs(all: List<ChartSeries>, how: Map<String, String> = emptyMap()): List<RecordedGraph> {
        val by = all.filter { it.points.isNotEmpty() }.associateBy { it.name }
        val out = mutableListOf<RecordedGraph>()
        fun add(part: RecordedGraph.Part, title: String, unit: String, vararg of: Pair<String, String>, top: Double? = null, scale: Double = 1.0) {
            val c = of.mapNotNull { (name, label) -> by[name]?.let { s -> RecordedCurve(label, s.points.map { it.timestamp * 1000 to it.value * scale }) } }
            // In a group the title says how the members' figures became one: "sum" of watts, but the "mean" of temperatures.
            val put = of.firstNotNullOfOrNull { (name, _) -> how[name]?.takeIf { by[name] != null } }?.let { HOW[it] ?: it }
            // All cards together may be above what one card can be.
            if (c.isNotEmpty()) out += RecordedGraph(part, if (put == null) title else "$title, $put", c, unit, top)
        }
        val machine = RecordedGraph.Part.Machine; val models = RecordedGraph.Part.Models; val group = RecordedGraph.Part.Group; val exchange = RecordedGraph.Part.Exchange
        val cards = by.keys.mapNotNull { Regex("^gpu/(\\d+)/").find(it)?.groupValues?.get(1)?.toInt() }.distinct().sorted()
        fun cards(what: String, plain: String) = cards.map { "gpu/$it/$what" to (if (cards.size > 1) "card ${it + 1}" else plain) }.toTypedArray() + arrayOf("gpu/$what" to plain)
        add(machine, "Graphics card, busy", " %", *cards("utilization", "busy"), top = 100.0)
        add(machine, "Graphics card, temperature", " °C", *cards("temperature", "chip"))
        add(machine, "Graphics card, power", " W", *cards("power", "power"))
        add(machine, "Graphics card, memory", " GB", *cards("memory_used", "used"), scale = 1 / 1024.0)
        add(machine, "Processors, busy", " %", "cpu/utilization" to "busy", top = 100.0)
        add(machine, "Processors, load", "", "cpu/load_average_1m" to "load")
        add(machine, "Memory free", " GB", "memory/available" to "free")
        add(machine, "Disk free", " GB", "disk/free" to "free")
        // The store answers the mean of its minutes, so these are amounts in a minute, whatever the window.
        add(models, "Tokens in a minute", "", "live/tokens_in" to "read", "live/tokens_out" to "written")
        add(models, "Calls in a minute", "", "live/calls" to "calls")
        add(models, "Speed, tokens a second", "", "engine/decode_tps" to "written", "engine/prefill_tps" to "read")
        add(models, "To the first word", " s", "engine/ttft_millis" to "wait", scale = 1 / 1000.0)
        for ((what, title) in listOf("tokens_out" to "Written in a minute, by model", "tokens_in" to "Read in a minute, by model", "calls" to "Calls in a minute, by model")) {
            val most = by.values.filter { it.name.startsWith("model/") && it.name.endsWith("/$what") }.sortedByDescending { s -> s.points.sumOf { it.value } }
            val more = most.size - MODELS
            add(models, if (more > 0) "$title (busiest $MODELS of ${most.size})" else title, "",
                *most.take(MODELS).map { it.name to plain(it.name.removePrefix("model/").removeSuffix("/$what")) }.toTypedArray())
        }
        add(exchange, "Trades in a minute", "", "exchange/trades" to "trades")
        add(exchange, "Open orders", "", "exchange/open_orders" to "orders")
        // One graph per currency: amounts of two currencies have no common scale.
        by.keys.filter { it.startsWith("exchange/volume/") }.sorted().forEach { n -> val code = plain(n.removePrefix("exchange/volume/")); add(exchange, "Traded in a minute, $code", " $code", n to "traded") }
        add(group, "Blocks in a minute", "", "consensus/blocks_per_minute" to "blocks")
        add(group, "Since the last block", " s", "consensus/seconds_since_block" to "time")
        add(group, "Members in touch", "", "consensus/members_in_touch" to "members")
        return out
    }

    private val HOW = mapOf("sum" to "together", "mean" to "on average", "highest" to "highest", "lowest" to "lowest")

    /** The tetnic writes the slash in a name as %2F, so that it does not part the name. */
    private fun plain(s: String) = try { java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") } catch (e: IllegalArgumentException) { s }

    /** The answer of `/admin/telemetry/group/series`. */
    fun group(json: String): GroupRecorded {
        val o = JSONObject(json); val a = o.optJSONArray("series") ?: JSONArray(); val m = o.optJSONArray("missing") ?: JSONArray()
        val how = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.has("statistic") }.associate { it.optString("name") to it.optString("statistic") }
        return GroupRecorded(graphs(series(json), how), o.optInt("members_asked"), o.optInt("members_answered"),
            (0 until m.length()).mapNotNull { m.optJSONObject(it) }.map { it.optString("member") to it.optString("reason") })
    }

    /** How long the choices on the page are, in seconds. */
    val windows = listOf(3_600L, 86_400L, 7 * 86_400L, 30 * 86_400L)
}
