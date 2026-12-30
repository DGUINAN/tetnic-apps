package io.vogsphere.tetnic.wallet.wallet

/**
 * My machines: the numbers of a whole fleet, added up the way the design document says.
 *
 * Source of truth: `memory/topics/p1r1/app-views/design/Views.tex`.
 * The rules R1-R7 and the traps T1-T5 are quoted by their number at every place they are applied. A rule that is
 * taken out of this file must make a test fail — that is what the tests in `FleetTest` are for, and it is the
 * condition Claude set for this step.
 *
 * Pure Kotlin: no Android, no Compose, no network. The sums are made on the phone (R6): no tetnic learns what the
 * person has elsewhere.
 */

/** The time selector. The steps are table 3 of the document, and nothing here is free to choose. */
enum class FleetRange(val label: String, val stepSeconds: Long, val points: Int, val barSeconds: Long) {
    SixHours("6 hours", 300L, 72, 1_800L),
    TwentyFourHours("24 hours", 300L, 288, 3_600L),
    SevenDays("7 days", 3_600L, 168, 21_600L),
    ThirtyDays("30 days", 21_600L, 120, 86_400L);
}

/**
 * One window for the whole page: the same `from`/`to`/step is asked of every machine, so the strips can be stacked
 * (T4). The end is the last full step, the start is a multiple of the step.
 */
data class FleetWindow(val from: Long, val to: Long, val step: Long, val bar: Long)
{
    val slots: List<Long> get() = List(((to - from) / step).toInt()) { from + it * step }

    companion object
    {
        fun of(range: FleetRange, nowSeconds: Long): FleetWindow
        {
            val to = Math.floorDiv(nowSeconds, range.stepSeconds) * range.stepSeconds
            return FleetWindow(to - range.points * range.stepSeconds, to, range.stepSeconds, range.barSeconds)
        }
    }
}

/** One tetnic's answer. `host` is the host name in its address: two members on one computer are one machine (T1). */
data class Answer(
        val entry: String,
        val host: String,
        val name: String,
        val group: String,
        val curves: List<ChartSeries>,
        val at: Long,
        val reached: Boolean)

/** One machine of the fleet: a host, with the members that live on it. */
data class MachineSum(
        val host: String,
        val members: List<String>,
        val groups: List<String>,
        /** R2: a machine that did not answer keeps its row, marked. */
        val reached: Boolean,
        val lastAnswerAt: Long,
        /** T2: what the machine's engine handled. Never called "written". */
        val tokensHandled: Double,
        /** T2: what its own engine wrote — only when `served/tokens_out` exists. Garkbit is building it. */
        val tokensWritten: Double?,
        val writesKnown: Boolean,
        /** T3: temperatures are never added; the fleet shows the highest. */
        val maxTemperatureC: Double?,
        /** The last value in the window: what is true now, which is what attention looks at. */
        val nowTemperatureC: Double? = null,
        /** The lowest free disk in the window, for the row; attention uses the last value. */
        val minDiskFreeWindow: Double? = null,
        /** T3: load in percent is averaged over the machines that answered. */
        val meanLoadPercent: Double?,
        /** The least free disk on the machine, with the unit the answer carried — never assumed (Claude, 12-20). */
        val diskFree: Double?,
        val diskFreeUnit: String?,
        /** How long accepted work waits for its block, `consensus/seconds_work_waiting`; null from a tetnic that does not say it yet. */
        val secondsWaiting: Double?,
        val curves: Map<String, List<Double?>>,
        /** R7: this row is the machine's last answer, not this one. */
        val stale: Boolean = false,
        val staleAgeSeconds: Long? = null)

/** The page's sums, with the remark R2 demands: how many machines they are made of, and who is missing. */
data class FleetSummary(
        val machines: List<MachineSum>,
        val counted: Int,
        val total: Int,
        val missing: List<String>,
        /** T4: a machine that answered with another step than asked is left out of the stack and named. */
        val stepMismatch: List<String>,
        /** The unit each curve came with, so a strip can label itself without asking the member again. */
        val units: Map<String, String> = emptyMap(),
        /** R7: machines shown from their last answer, with their age, and not in the sums. */
        val stale: List<String> = emptyList())

/** One strip of the graph panel: one measure, one scale, on the shared time axis. */
data class Strip(val measure: String, val unit: String, val total: List<Double?>,
                 val parts: Map<String, List<Double?>>)

/** What needs attention, in the document's order, with the reason next to the limit. */
data class Attention(val machine: String, val words: String, val severity: String)

object Fleet
{
    /** Where a member may state the minutes a point covers, until the answer carries the field (S6). */
    private val MINUTES_KEY = Regex("""[?&]minutes_per_point=(\d+)""")

    /** Curves of the hardware are taken once per machine; curves of the activity are added (T1). */
    private val HARDWARE = listOf("gpu/", "cpu/", "memory/", "disk/")
    private val TOKEN_CURVES = listOf("live/tokens_in", "live/tokens_out")
    private const val SERVED_OUT = "served/tokens_out"
    private const val SERVED_IN = "served/tokens_in"

    /** The limits of the attention list, each with the reason the document gives. */
    const val HOT_C = 90.0            // "hot": at or above this, a card is cooking itself
    const val WARM_C = 84.0           // "warm": the V100s run 80-84 under full load, so lower warns all day
    const val DISK_FREE_MIN_BYTES = 20.0 * 1_024 * 1_024 * 1_024   // below 20 GB, say so
    const val WAITING_SECONDS = 120.0 // accepted work without a block for 2 minutes. The age of the last block says nothing: a quiet group makes none
    const val WAITING_CURVE = "consensus/seconds_work_waiting"

    /** Is a curve one of the machine's hardware, which must not be added member on member (T1)? */
    fun hardware(name: String): Boolean = HARDWARE.any { name.startsWith(it) }

    /**
     * The values of one curve on the window's slots. A slot with no point is null: a gap is a gap, never zero (R1).
     * A curve whose step is not the window's step is not used at all — the caller names it (T4).
     */
    fun slotsOf(curve: ChartSeries, window: FleetWindow): List<Double?>
    {
        val bySlot = HashMap<Long, Double>()
        for (p in curve.points)
        {
            val slot = Math.floorDiv(p.timestamp, window.step) * window.step
            if (slot >= window.from && slot < window.to) bySlot[slot] = p.value
        }
        return window.slots.map { bySlot[it] }
    }

    fun fits(curve: ChartSeries, window: FleetWindow): Boolean = curve.stepSeconds == window.step

    /**
     * Group the answers into machines and make the sums.
     *
     * T1 one machine per host; T3 amounts and means; T4 same slots; R1 gaps; R2 who is missing; T2 handled, not
     * written.
     */
    fun machines(answers: List<Answer>, window: FleetWindow, nowSeconds: Long = 0L): FleetSummary
    {
        val mismatch = LinkedHashSet<String>()
        val byHost = LinkedHashMap<String, MutableList<Answer>>()
        for (a in answers) byHost.getOrPut(a.host) { mutableListOf() }.add(a)

        val machines = byHost.map { (host, on) ->
            val reached = on.filter { it.reached }
            // R7: a machine that did not answer this time is shown with its last answer and its age, and it is left
            // out of the sums and of "6 of 7" (Claude, 2026-12-20: keeping the answer and then ignoring it turned the
            // row into 0 tokens, which looks like a machine that did nothing).
            val stale = reached.isEmpty() && on.any { it.curves.isNotEmpty() }
            val source = if (reached.isNotEmpty()) reached else on
            val usable = LinkedHashMap<String, MutableList<ChartSeries>>()
            for (a in source) for (c in a.curves)
            {
                if (!fits(c, window)) { mismatch.add("${a.name} — ${c.name}"); continue }
                usable.getOrPut(c.name) { mutableListOf() }.add(c)
            }
            // T1: hardware curves are taken once per machine, not added member on member.
            // T1: hardware is taken ONCE per machine. One member's curve is enough, and the newest answer is the
            // one to take it from — adding two members' `disk/free` would double the free disk (Claude, 12-20).
            // A stale machine has no reached answer, and its row must not lose temperature, load and disk while the
            // last answer is on the phone (Claude, 2026-12-20): the newest of the source, not of the reached.
            val newest = source.maxByOrNull { it.at }
            fun hardwareCurve(name: String): List<ChartSeries> =
                    newest?.curves?.filter { it.name == name && it.stepSeconds == window.step } ?: emptyList()
            fun hardwareLike(prefix: String, contains: String): List<ChartSeries> =
                    newest?.curves?.filter {
                        it.name.startsWith(prefix) && it.name.contains(contains) && it.stepSeconds == window.step
                    } ?: emptyList()
            val temps = hardwareLike("gpu/", "temp")
            // `cpu/load_average_1m` has the unit "load", not percent: it never joins the mean of utilisation (Claude).
            val loads = hardwareCurve("cpu/utilization")
            val disks = hardwareCurve("disk/free")
            val diskUnit = hardwareCurve("disk/free").firstOrNull { it.unit.isNotBlank() }?.unit
            val waiting = usable[WAITING_CURVE]?.flatMap { it.points }
                    ?.filter { it.timestamp in window.from until window.to }?.maxByOrNull { it.timestamp }?.value

            MachineSum(
                    host = host,
                    members = on.map { it.name }.sorted(),
                    groups = on.map { it.group }.filter { it.isNotEmpty() }.distinct().sorted(),
                    reached = reached.isNotEmpty(),
                    lastAnswerAt = on.maxOf { it.at },
                    stale = stale,
                    staleAgeSeconds = if (stale && nowSeconds > 0) nowSeconds - on.maxOf { it.at } else null,
                    // T3: the store answers the MEAN OF ITS MINUTES. An amount is that mean times the minutes the
                    // point covers — the answer does not say how many, so the window's step says it: step/60
                    // (Claude, 2026-12-20: adding the points as they are is 5x too low at step 300, 60x at 3600).
                    tokensHandled = TOKEN_CURVES.flatMap { n -> usable[n] ?: emptyList() }
                            .sumOf { c -> c.points.filter { it.timestamp in window.from until window.to }.sumOf { it.value } }
                            * (window.step / 60.0),
                    tokensWritten = (usable[SERVED_OUT] ?: emptyList())
                            .sumOf { c -> c.points.filter { it.timestamp in window.from until window.to }.sumOf { it.value } }
                            .let { it * (window.step / 60.0) }
                            .takeIf { usable.containsKey(SERVED_OUT) },
                    writesKnown = usable.containsKey(SERVED_OUT) || usable.containsKey(SERVED_IN),
                    // The row may show the highest of the window; attention looks at the last value (Claude, 12-20:
                    // with 7 days open, a card that was hot on Monday is not "hot" today).
                    maxTemperatureC = temps.flatMap { it.points }.map { it.value }.maxOrNull(),
                    nowTemperatureC = temps.flatMap { it.points }.filter { it.timestamp in window.from until window.to }
                            .maxByOrNull { it.timestamp }?.value,
                    meanLoadPercent = loads.flatMap { it.points.filter { q -> q.timestamp in window.from until window.to } }
                            .map { it.value }.average().takeIf { !it.isNaN() },
                    diskFree = disks.flatMap { it.points.filter { q -> q.timestamp in window.from until window.to } }
                            .maxByOrNull { it.timestamp }?.value,   // the newest: what is free now, not on Monday
                    minDiskFreeWindow = disks.flatMap { it.points.filter { q -> q.timestamp in window.from until window.to } }
                            .map { it.value }.minOrNull(),
                    diskFreeUnit = diskUnit,
                    secondsWaiting = waiting,
                    // T1 again, where it matters most: the drawn curve. Hardware is one machine's curve, taken
                    // once; activity is added across the members. Merging hardware member on member draws a machine
                    // with twice the disk and five times its power (Claude, 2026-12-20).
                    curves = usable.mapValues { (name, cs) ->
                        mergeCurve(name, if (hardware(name)) hardwareCurve(name) else cs, window) })
        }.sortedBy { it.host }

        val missing = machines.filterNot { it.reached }.map { it.host }
        val staleHosts = machines.filter { it.stale }.map { it.host }
        val units = LinkedHashMap<String, String>()
        for (a in answers) for (c in a.curves) units.putIfAbsent(c.name, c.unit)
        return FleetSummary(machines, machines.count { it.reached }, machines.size, missing, mismatch.toList(), units, staleHosts)
    }

    /**
     * Several members of one machine, one curve. Hardware is a mean over what answered (T3); activity is added,
     * and a slot nobody measured stays a gap (R1).
     */
    private fun mergeCurve(name: String, curves: List<ChartSeries>, window: FleetWindow): List<Double?>
    {
        val per = curves.map { slotsOf(it, window) }
        if (per.isEmpty()) return window.slots.map { null }
        return (0 until window.slots.size).map { i ->
            val vals = per.mapNotNull { it[i] }
            when {
                vals.isEmpty() -> null                                        // R1: a gap is a gap
                hardware(name) && !name.startsWith("disk/") -> vals.average() // T3: means, never sums
                else -> vals.sum()                                            // T1: activity is added
            }
        }
    }

    /**
     * The strips: one per ticked measure, all on the same time axis, never two scales over each other.
     * A machine that answered with the wrong step is not in the stack (T4) — it is named in the summary.
     */
    fun strips(summary: FleetSummary, ticked: List<String>, window: FleetWindow): List<Strip> =
            ticked.map { measure ->
                val parts = LinkedHashMap<String, List<Double?>>()
                for (m in summary.machines.filter { it.reached }) m.curves[measure]?.let { parts[m.host] = it }
                val total = (0 until window.slots.size).map { i ->
                    val vals = parts.values.mapNotNull { it[i] }
                    if (vals.isEmpty()) null else if (hardware(measure)) vals.max()!! else vals.sum()   // T3
                }
                Strip(measure, unitOf(summary, measure), total, parts)
            }

    private fun unitOf(summary: FleetSummary, measure: String): String = summary.units[measure] ?: ""

    /**
     * Free disk in GB, from the unit the answer carried. The member reports `disk/free` in GB today
     * (`Recorded.kt`), and Claude's rule is to take the unit from the answer and not assume bytes: a number whose
     * unit we do not know is a number we do not turn into a warning.
     */
    fun diskGb(value: Double?, unit: String?): Double? = when (unit?.trim()?.lowercase())
    {
        null, "" -> null
        "gb", "gib", "gigabyte" -> value
        "mb", "mib", "megabyte" -> value?.let { it / 1024.0 }
        "tb", "tib" -> value?.let { it * 1024.0 }
        "b", "bytes" -> value?.let { it / (1024.0 * 1024.0 * 1024.0) }
        else -> null
    }

    /**
     * The minutes one point of an amount curve covers. The member's answer does not say — so the app infers it from the window's step and SAYS SO.
     * When the member carries `minutes_per_point` on the series, that wins and the words lose the "about".
     */
    fun minutesPerPoint(curve: ChartSeries, window: FleetWindow): Pair<Long, Boolean>
    {
        val stated = MINUTES_KEY.find(curve.name)?.groupValues?.get(1)?.toLongOrNull()
        return stated?.let { it to false } ?: (window.step / 60L) to true
    }

    /** An amount we had to infer is labelled as inferred. A number is allowed to say what it is. */
    fun amountWords(value: Double, inferred: Boolean, stepMinutes: Long): String =
            (if (inferred) "about " else "") + tokens(value) +
                    (if (inferred) " (mean x ${stepMinutes} min per point)" else "")

    /** Tokens are whole numbers; a big count is written the way a person reads it. */
    fun tokens(n: Double): String = when
    {
        n >= 1_000_000_000 -> String.format(java.util.Locale.US, "%.1f B", n / 1_000_000_000)
        n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1f M", n / 1_000_000)
        n >= 1_000 -> String.format(java.util.Locale.US, "%.1f k", n / 1_000)
        else -> n.toLong().toString()
    }

    /** R2: the page says how many machines the sums are made of, and who is missing. */
    fun countedWords(summary: FleetSummary): String =
            if (summary.missing.isEmpty()) "${summary.counted} machines"
            else "${summary.counted} of ${summary.total} machines — not reached: ${summary.missing.joinToString(", ")}"

    /** The one sentence at the top: the most urgent thing, named, with its reason. */
    fun sentence(summary: FleetSummary, nowSeconds: Long): String
    {
        attention(summary)?.let { return "${it.machine}: ${it.words}" }
        val written = summary.machines.mapNotNull { it.tokensWritten }.sum()
        val handled = summary.machines.sumOf { it.tokensHandled }
        return if (summary.machines.any { it.writesKnown })
            "${countedWords(summary)}; ${tokens(written)} tokens written by their own engines, ${tokens(handled)} handled."
        else
            // T2: no `served/` curve yet, so no sum of "written" — the page says handled and nothing else.
            "${countedWords(summary)}; ${tokens(handled)} tokens handled (written by their own engines: not measured yet)."
    }

    /** The attention list, in the document's order, one place, each limit with its reason. */
    fun attention(summary: FleetSummary): Attention?
    {
        summary.missing.firstOrNull()?.let { return Attention(it, "not reached", "problem") }
        // Every machine is asked for the worst first: a warm machine must not hide a hot one (Claude, 12-20).
        summary.machines.forEach {
            it.nowTemperatureC?.let { t -> if (t >= HOT_C) return Attention(it.host, "hot at ${t.toInt()}°C", "problem") }
        }
        summary.machines.forEach {
            it.nowTemperatureC?.let { t -> if (t >= WARM_C) return Attention(it.host, "warm at ${t.toInt()}°C", "warm") }
        }
        summary.machines.forEach {
            // Not the age of the last block: a quiet group makes none and is healthy.
            val waiting = it.secondsWaiting
            if (waiting != null && waiting >= WAITING_SECONDS)
                return Attention(it.host, "work waiting for ${(waiting / 60).toInt()} minutes", "problem")
        }
        summary.machines.forEach {
            val gb = diskGb(it.diskFree, it.diskFreeUnit)   // the last value: what is true now
            if (gb != null && gb < 20.0)
                return Attention(it.host, "disk low: ${gb.toInt()} GB free", "problem")
        }
        return null
    }
}
