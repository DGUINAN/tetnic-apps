package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone

/** The name of the app's chart tool — what the model calls. */
const val APP_SHOW_CHART = "app_show_chart"

/**
 * One point of a series: seconds UTC and the value. A gap is a missing point, never 0
 * (admin-telemetry head.md, 2026-12-16: data feeds for graphs).
 */
data class ChartPoint(val timestamp: Long, val value: Double)

/**
 * One named time series. This is the admin-telemetry shape — ONE shape for every curve
 * (`admin_telemetry_series`, `user_usage_series`): name, unit, step_seconds, and points as
 * `[timestamp_seconds_utc, value]` pairs. "Portal, app and app_show_chart draw this shape and nothing
 * else" — so this is exactly what [ChartSpec.series] holds.
 */
data class ChartSeries(val name: String, val unit: String, val stepSeconds: Long, val points: List<ChartPoint>)

/**
 * A parsed `app_show_chart` call: what the app draws. Pure data — the drawing lives in
 * ui/components/ChartCard; persistence (ChatState) round-trips it through [toJson]/[fromJson].
 *
 * The design (§1) lists a top-level `unit` as an input; the telemetry shape carries the unit inside each
 * series, so the series' own unit wins and a top-level unit is only a fallback for series without one.
 */
data class ChartSpec(val title: String, val kind: String, val series: List<ChartSeries>) {

    fun toJson(): JSONObject = JSONObject()
        .put("title", title)
        .put("kind", kind)
        .put("series", JSONArray().apply {
            series.forEach { s ->
                put(JSONObject()
                    .put("name", s.name)
                    .put("unit", s.unit)
                    .put("step_seconds", s.stepSeconds)
                    .put("points", JSONArray().apply {
                        s.points.forEach { p -> put(JSONArray().put(p.timestamp).put(p.value)) }
                    }))
            }
        })

    companion object {
        /** Read a stored chart; null when the shape is not what it should be (old or corrupt storage). */
        fun fromJson(o: JSONObject): ChartSpec? {
            val title = o.optString("title", "")
            val kind = o.optString("kind", "")
            if (title.isBlank() || kind.isBlank()) return null
            val arr = o.optJSONArray("series") ?: return null
            val series = mutableListOf<ChartSeries>()
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: return null
                val name = s.optString("name", "")
                val pts = s.optJSONArray("points") ?: return null
                if (name.isBlank() || pts.length() == 0) return null
                val points = mutableListOf<ChartPoint>()
                for (j in 0 until pts.length()) {
                    val pair = pts.optJSONArray(j) ?: return null
                    if (pair.length() != 2) return null
                    val ts = pair.opt(0); val v = pair.opt(1)
                    if (ts !is Number || v !is Number) return null
                    points.add(ChartPoint(ts.toLong(), v.toDouble()))
                }
                series.add(ChartSeries(name, s.optString("unit", ""), s.optLong("step_seconds", 0), points))
            }
            if (series.isEmpty()) return null
            return ChartSpec(title, kind, series)
        }
    }
}

/** The result of parsing one `app_show_chart` call: either the spec or what was wrong, never both. */
data class ChartParse(val spec: ChartSpec?, val error: String?)

/**
 * What an app tool answers the model: the result text it sees ("shown", or what was wrong so it can repair
 * the call — design §1), and, when the tool drew something, what the app shows the user.
 */
data class ToolOutcome(val result: String, val chart: ChartSpec? = null)

/**
 * The app's own tools: their OpenAI definitions (sent with the chat request — the server offers them to the
 * model, the tetnic) and the parsing of their arguments. Pure Kotlin — no
 * Android, testable on the JVM.
 *
 * The series shape is the admin-telemetry shape and nothing else (head.md 2026-12-16): a model that read
 * `admin_telemetry_series` or `user_usage_series` can hand its curves to `app_show_chart` unchanged.
 * Limits are generous sanity caps, not design numbers: anything outside them gets a message the model can
 * act on rather than a broken picture (design §1: "answers 'shown' or says what was wrong").
 */
object AppTools {

    val KINDS = listOf("line", "bar", "pie", "table")
    const val MAX_SERIES = 12
    const val MAX_POINTS = 500
    const val MAX_TITLE = 200

    /** The app's tool definitions, OpenAI shape. Today only `app_show_chart`; `app_show_svg` is blocked. */
    fun definitions(): JSONArray {
        val seriesItem = JSONObject()
            .put("type", "object")
            .put("properties", JSONObject()
                .put("name", JSONObject().put("type", "string")
                    .put("description", "The series' name, shown in the legend."))
                .put("unit", JSONObject().put("type", "string")
                    .put("description", "The unit of the values. Optional."))
                .put("step_seconds", JSONObject().put("type", "number")
                    .put("description", "Expected seconds between points; a gap is a missing point, "
                        + "never 0. Optional."))
                .put("points", JSONObject().put("type", "array")
                    .put("description", "[timestamp_seconds_utc, value] pairs, oldest first. At least one.")))
            .put("required", JSONArray().put("name").put("points"))
        val seriesProp = JSONObject()
            .put("type", "array")
            .put("description", "One or more named time series.")
            .put("items", seriesItem)
        val properties = JSONObject()
            .put("title", JSONObject().put("type", "string")
                .put("description", "The chart's title, shown above it."))
            .put("kind", JSONObject()
                .put("type", "string")
                .put("enum", KINDS)
                .put("description", "line, bar, pie or table. A line over time is the natural drawing of "
                    + "a telemetry curve; pie shows one slice per series (the sum of its values)."))
            .put("series", seriesProp)
            .put("unit", JSONObject().put("type", "string")
                .put("description", "Fallback unit for series that carry none. Optional."))
        val parameters = JSONObject()
            .put("type", "object")
            .put("properties", properties)
            .put("required", JSONArray().put("title").put("kind").put("series"))
        val function = JSONObject()
            .put("name", APP_SHOW_CHART)
            .put("description", "Draw a chart in the chat for the user to see. It only shows: it reads "
                + "nothing from the device and starts nothing. Answers \"shown\" when the chart was drawn, "
                + "or what was wrong so you can repair the call. The series shape is the telemetry shape: "
                + "name, unit, step_seconds, and points as [timestamp_seconds_utc, value] pairs — hand "
                + "curves from admin_telemetry_series or user_usage_series over unchanged.")
            .put("parameters", parameters)
        return JSONArray().put(JSONObject().put("type", "function").put("function", function))
    }

    /**
     * Parse one `app_show_chart` call's arguments. Every problem answers with what was wrong and how to
     * fix it, so the model can repair the call (design §1). Nothing here throws.
     */
    fun parseChartArguments(args: String): ChartParse {
        val o = try {
            JSONObject(args)
        } catch (e: Exception) {
            return ChartParse(null, "$APP_SHOW_CHART: the arguments are not a JSON object (${e.message}). "
                    + "Send {\"title\": ..., \"kind\": ..., \"series\": [{\"name\": ..., \"unit\": ..., "
                    + "\"step_seconds\": ..., \"points\": [[timestamp, value], ...]}]}.")
        }

        val title = o.opt("title")
        if (title !is String || title.isBlank())
            return ChartParse(null, "$APP_SHOW_CHART: 'title' is missing or blank; send a non-empty string title.")
        if (title.length > MAX_TITLE)
            return ChartParse(null, "$APP_SHOW_CHART: the title is longer than $MAX_TITLE characters; shorten it.")

        val rawKind = o.opt("kind")
        if (rawKind !is String)
            return ChartParse(null, "$APP_SHOW_CHART: 'kind' is missing; send one of ${KINDS.joinToString(", ")}.")
        val kind = rawKind.trim().lowercase()
        if (kind !in KINDS)
            return ChartParse(null, "$APP_SHOW_CHART: 'kind' must be one of ${KINDS.joinToString(", ")}; got '$rawKind'.")

        val seriesArr = o.optJSONArray("series")
        if (seriesArr == null || seriesArr.length() == 0)
            return ChartParse(null, "$APP_SHOW_CHART: 'series' is missing or empty; send at least one series, "
                    + "each with a \"name\" and \"points\" as [[timestamp_seconds_utc, value], ...].")
        if (seriesArr.length() > MAX_SERIES)
            return ChartParse(null, "$APP_SHOW_CHART: at most $MAX_SERIES series; got ${seriesArr.length()}. "
                    + "Send fewer series.")

        val fallbackUnit = (o.opt("unit") as? String).orEmpty().trim()

        val series = mutableListOf<ChartSeries>()
        for (i in 0 until seriesArr.length()) {
            val s = seriesArr.optJSONObject(i)
            if (s == null)
                return ChartParse(null, "$APP_SHOW_CHART: series[$i] is not an object; send "
                        + "{\"name\": \"...\", \"unit\": \"...\", \"step_seconds\": ..., "
                        + "\"points\": [[timestamp, value], ...]} for each series.")
            val name = s.opt("name")
            if (name !is String || name.isBlank())
                return ChartParse(null, "$APP_SHOW_CHART: series[$i] has no name; every series needs a name.")
            val unit = (s.opt("unit") as? String)?.trim().orEmpty().ifBlank { fallbackUnit }
            val step = when (val raw = s.opt("step_seconds")) {
                is Number -> raw.toLong()
                null -> 0L
                else -> return ChartParse(null, "$APP_SHOW_CHART: series '${name}' has a step_seconds that is "
                        + "not a number.")
            }
            if (step < 0)
                return ChartParse(null, "$APP_SHOW_CHART: series '${name}' has a negative step_seconds; send "
                        + "the expected seconds between points, or omit it.")
            val points = readPoints(s.opt("points"))
            if (points == null)
                return ChartParse(null, "$APP_SHOW_CHART: series '${name}' has no points; send \"points\" as "
                        + "an array of [timestamp_seconds_utc, value] pairs, at least one pair.")
            if (points.isEmpty())
                return ChartParse(null, "$APP_SHOW_CHART: series '${name}' has no points; send at least one "
                        + "[timestamp_seconds_utc, value] pair. A gap is a missing point, never 0.")
            if (points.size > MAX_POINTS)
                return ChartParse(null, "$APP_SHOW_CHART: series '${name}' has ${points.size} points; at most "
                        + "$MAX_POINTS. Ask for a narrower range, or fewer points.")
            series.add(ChartSeries(name, unit, step, points))
        }

        if (kind == "pie" && series.sumOf { s -> s.points.sumOf { it.value } } <= 0.0)
            return ChartParse(null, "$APP_SHOW_CHART: a pie chart needs at least one positive value; "
                    + "the sums of the series are all zero or negative.")

        return ChartParse(ChartSpec(title.trim(), kind, series), null)
    }

    /** The points array, or null when it is not an array of [number, number] pairs. */
    private fun readPoints(v: Any?): List<ChartPoint>? {
        val arr = v as? JSONArray ?: return null
        val out = mutableListOf<ChartPoint>()
        for (i in 0 until arr.length()) {
            val pair = arr.optJSONArray(i) ?: return null
            if (pair.length() != 2) return null
            val ts = pair.opt(0)
            val value = pair.opt(1)
            if (ts !is Number || value !is Number) return null
            val d = value.toDouble()
            if (d.isNaN() || d.isInfinite()) return null
            out.add(ChartPoint(ts.toLong(), d))
        }
        return out
    }
}

/**
 * A one-line summary of the chart for TalkBack and for anything that cannot see the Canvas: the time range,
 * and up to ten points per series (the table kind lists every value for a full reading).
 */
fun ChartSpec.accessibilitySummary(): String = buildString {
    append(kind.replaceFirstChar { it.uppercase() }).append(" chart \"").append(title).append("\". ")
    val stamps = series.flatMap { s -> s.points.map { it.timestamp } }
    if (stamps.isNotEmpty()) {
        append("From ").append(formatUtcTime(stamps.min())).append(" to ").append(formatUtcTime(stamps.max())).append(". ")
    }
    series.forEachIndexed { i, s ->
        if (i > 0) append(' ')
        append(s.name)
        if (s.unit.isNotBlank()) append(" (").append(s.unit).append(")")
        append(": ").append(s.points.size).append(" points")
        val shown = s.points.take(10)
        if (shown.isNotEmpty()) {
            append(": ")
            append(shown.joinToString(", ") { "${formatNumber(it.value)} at ${formatUtcTime(it.timestamp)}" })
            if (s.points.size > 10) append(", …")
        }
    }
}

/** "MM-dd HH:mm" in UTC — the chart's time axis and TalkBack summaries. */
fun formatUtcTime(timestampSeconds: Long): String {
    val fmt = java.text.SimpleDateFormat("MM-dd HH:mm", Locale.US)
    fmt.timeZone = TimeZone.getTimeZone("UTC")
    return fmt.format(java.util.Date(timestampSeconds * 1000L))
}

/** 3.0 → "3", 2.5 → "2.5": no trailing zeros, no scientific notation. */
fun formatNumber(v: Double): String {
    if (!v.isInfinite() && v == v.toLong().toDouble()) return v.toLong().toString()
    return String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
}