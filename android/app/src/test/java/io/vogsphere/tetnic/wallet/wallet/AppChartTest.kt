package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parsing of `app_show_chart` (mobile-app design §1 + admin-telemetry head.md 2026-12-16): the series
 * parameter is the telemetry shape — name, unit, step_seconds, points as [timestamp_seconds_utc, value]
 * pairs — and every problem answers with what was wrong so the model can repair the call.
 */
class AppChartTest {

    private val telemetrySeries =
        """[{"name":"gpu/0/temperature","unit":"°C","step_seconds":60,
           |"points":[[1797377280,61.5],[1797377340,62.0],[1797377400,61.0]]}]""".trimMargin()

    private fun chartJson(kind: String = "line", series: String = telemetrySeries): String =
        """{"title":"GPU temperature","kind":"$kind","series":$series}"""

    @Test
    fun parsesTheTelemetryShape() {
        val r = AppTools.parseChartArguments(chartJson())
        assertNull(r.error)
        val spec = r.spec ?: return error("no spec")
        assertEquals("GPU temperature", spec.title)
        assertEquals("line", spec.kind)
        val s = spec.series[0]
        assertEquals("gpu/0/temperature", s.name)
        assertEquals("°C", s.unit)
        assertEquals(60L, s.stepSeconds)
        assertEquals(3, s.points.size)
        assertEquals(1797377280L, s.points[0].timestamp)
        assertEquals(61.5, s.points[0].value, 0.0001)
        assertEquals(62.0, s.points[1].value, 0.0001)
    }

    @Test
    fun unitIsPerSeriesAndTopLevelIsOnlyAFallback() {
        val noUnit = """[{"name":"calls","points":[[0,5],[60,7]]}]"""
        val r = AppTools.parseChartArguments(
            """{"title":"t","kind":"line","unit":"calls/h","series":$noUnit}""")
        assertNull(r.error)
        assertEquals("calls/h", r.spec!!.series[0].unit)
        // The series' own unit wins over the fallback.
        val own = """[{"name":"calls","unit":"ms","points":[[0,5]]}]"""
        val r2 = AppTools.parseChartArguments(
            """{"title":"t","kind":"line","unit":"calls/h","series":$own}""")
        assertEquals("ms", r2.spec!!.series[0].unit)
    }

    @Test
    fun kindIsTrimmedAndCaseInsensitive() {
        val r = AppTools.parseChartArguments(chartJson(kind = " LINE "))
        assertNull(r.error)
        assertEquals("line", r.spec!!.kind)
    }

    @Test
    fun allKindsParse() {
        for (kind in AppTools.KINDS) {
            val r = AppTools.parseChartArguments(chartJson(kind = kind))
            assertNull("kind $kind: ${r.error}", r.error)
            assertEquals(kind, r.spec!!.kind)
        }
    }

    @Test
    fun barAcceptsManyPointsNow() {
        // The telemetry shape is points over time for every kind; the old one-number-per-series rule is gone.
        val r = AppTools.parseChartArguments(chartJson(kind = "bar"))
        assertNull(r.error)
        assertEquals(3, r.spec!!.series[0].points.size)
    }

    @Test
    fun rejectsBadKind() {
        val r = AppTools.parseChartArguments(chartJson(kind = "scatter"))
        assertNotNull(r.error)
        assertTrue(r.error!!.contains("line, bar, pie, table"))
        assertNull(r.spec)
    }

    @Test
    fun rejectsMissingTitle() {
        val r = AppTools.parseChartArguments("""{"kind":"line","series":$telemetrySeries}""")
        assertNotNull(r.error)
        assertTrue(r.error!!.contains("title"))
    }

    @Test
    fun rejectsEmptySeries() {
        val r = AppTools.parseChartArguments("""{"title":"t","kind":"line","series":[]}""")
        assertNotNull(r.error)
        assertTrue(r.error!!.contains("series"))
    }

    @Test
    fun rejectsSeriesWithoutPoints() {
        val r = AppTools.parseChartArguments("""{"title":"t","kind":"line","series":[{"name":"x"}]}""")
        assertNotNull(r.error)
        assertTrue(r.error!!.contains("points"))
    }

    @Test
    fun rejectsNonNumericValue() {
        val r = AppTools.parseChartArguments(
            """{"title":"t","kind":"line","series":[{"name":"x","points":[[0,"hot"]]}]}""")
        assertNotNull(r.error)
        assertTrue(r.error!!.contains("points"))
    }

    @Test
    fun rejectsMalformedPair() {
        val r = AppTools.parseChartArguments(
            """{"title":"t","kind":"line","series":[{"name":"x","points":[[0]]}]}""")
        assertNotNull(r.error)
    }

    @Test
    fun rejectsTooManyPoints() {
        val points = (0..500).joinToString(",") { "[$it,1]" }
        val r = AppTools.parseChartArguments(
            """{"title":"t","kind":"line","series":[{"name":"x","points":[$points]}]}""")
        assertNotNull(r.error)
        assertTrue(r.error!!.contains("500"))
        assertTrue(r.error!!.contains("narrower range"))
    }

    @Test
    fun pieNeedsPositiveSum() {
        val zeros = """{"title":"t","kind":"pie","series":[{"name":"x","points":[[0,0],[60,0]]}]}"""
        val r = AppTools.parseChartArguments(zeros)
        assertNotNull(r.error)
        assertTrue(r.error!!.contains("positive"))
    }

    @Test
    fun pieAcceptsPositiveSum() {
        val ok = """{"title":"t","kind":"pie","series":[{"name":"x","points":[[0,5],[60,7]]}]}"""
        val r = AppTools.parseChartArguments(ok)
        assertNull(r.error)
    }

    @Test
    fun rejectsNotJson() {
        val r = AppTools.parseChartArguments("not json")
        assertNotNull(r.error)
        assertTrue(r.error!!.contains("JSON object"))
    }

    @Test
    fun summaryMentionsTitleRangeAndSeries() {
        val spec = AppTools.parseChartArguments(chartJson()).spec ?: return error("no spec")
        val summary = spec.accessibilitySummary()
        assertTrue(summary.contains("Line chart"))
        assertTrue(summary.contains("GPU temperature"))
        assertTrue(summary.contains("gpu/0/temperature"))
        assertTrue(summary.contains("°C"))
        assertTrue(summary.contains("3 points"))
        assertTrue(summary.contains("61.5"))
        assertTrue(summary.contains("From "))
        assertTrue(summary.contains("to "))
    }

    @Test
    fun jsonRoundTrip() {
        val spec = AppTools.parseChartArguments(chartJson()).spec ?: return error("no spec")
        val back = ChartSpec.fromJson(spec.toJson())
        assertEquals(spec, back)
    }

    @Test
    fun fromJsonRejectsGarbage() {
        assertNull(ChartSpec.fromJson(JSONObject("{}")))
        assertNull(ChartSpec.fromJson(JSONObject("""{"title":"t","kind":"line","series":[]}""")))
    }

    @Test
    fun definitionsAreOpenAiShaped() {
        val defs = AppTools.definitions()
        assertEquals(1, defs.length())
        val fn = defs.getJSONObject(0).getJSONObject("function")
        assertEquals(APP_SHOW_CHART, fn.getString("name"))
        val params = fn.getJSONObject("parameters")
        assertEquals("object", params.getString("type"))
        val req = params.getJSONArray("required")
        assertEquals(3, req.length())
        assertEquals("title", req.getString(0))
        assertEquals("kind", req.getString(1))
        assertEquals("series", req.getString(2))
        val props = params.getJSONObject("properties")
        assertTrue(props.has("title"))
        assertTrue(props.has("kind"))
        assertTrue(props.has("series"))
        assertTrue(props.has("unit"))
        val item = props.getJSONObject("series").getJSONObject("items")
        assertEquals("object", item.getString("type"))
        val itemReq = item.getJSONArray("required")
        assertEquals(2, itemReq.length())
        assertEquals("name", itemReq.getString(0))
        assertEquals("points", itemReq.getString(1))
        assertTrue(item.getJSONObject("properties").has("points"))
        assertTrue(item.getJSONObject("properties").has("step_seconds"))
    }

    @Test
    fun utcTimeIsUtc() {
        assertEquals("01-01 00:00", formatUtcTime(0L))
        assertEquals("12-15 23:28", formatUtcTime(1797377280L))
    }

    @Test
    fun formatNumberTrimsTrailingZeros() {
        assertEquals("3", formatNumber(3.0))
        assertEquals("2.5", formatNumber(2.5))
        assertEquals("61.5", formatNumber(61.5))
        assertEquals("0", formatNumber(0.0))
    }
}