package io.vogsphere.tetnic.wallet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.ChartSeries
import io.vogsphere.tetnic.wallet.wallet.ChartSpec
import io.vogsphere.tetnic.wallet.wallet.accessibilitySummary
import io.vogsphere.tetnic.wallet.wallet.formatNumber
import io.vogsphere.tetnic.wallet.wallet.formatUtcTime

/**
 * A chart the app drew itself for the chat (mobile-app design §1, `app_show_chart`): Compose Canvas, no
 * chart library — the same idiom as the usage graphs in UsageScreen — in the app's own Tet colors, with a
 * text summary for TalkBack, because a Canvas says nothing on its own. Nothing in it is tappable: a picture
 * is only ever a picture (design §1, Safety).
 *
 * The series are the admin-telemetry shape (head.md 2026-12-16): points are [timestamp_seconds_utc, value]
 * pairs, so the x axis is time and the y axis the value. A gap is a missing point, never 0 — a line breaks
 * where the samples are further apart than the series' step, and a bar simply has no bar there.
 *
 * Light and dark: the colors come from the Tet tokens, which are the app's scheme colors (Theme.kt defines
 * one scheme today); the palette is picked for contrast against Tet.Card/Tet.Bg, so the chart reads the
 * same in either scheme and follows the tokens if the theme ever gains a light one.
 */
@Composable
fun ChartCard(spec: ChartSpec, drewBy: String, modifier: Modifier = Modifier) {
    val summary = spec.accessibilitySummary()
    Card(
        colors = CardDefaults.cardColors(containerColor = Tet.Card),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    spec.title,
                    color = Tet.Ink,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (drewBy.isBlank()) "drawn by the agent" else "drawn by $drewBy",
                    color = Tet.Muted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            when (spec.kind) {
                "line" -> LineChart(spec, summary)
                "bar" -> BarChart(spec, summary)
                "pie" -> PieChart(spec, summary)
                else -> TableChart(spec)
            }
            if (spec.kind != "table") Legend(spec)
        }
    }
}

/** The series palette: Tet tokens, distinct on Tet.Card, cycled when there are more series than colors. */
private val palette = listOf(Tet.Green, Tet.Teal, Tet.Lime, Tet.Warn)

private fun chartColor(i: Int): Color = palette[i % palette.size]

/** The shared time domain of all series, so curves drawn together line up. */
private fun timeDomain(spec: ChartSpec): Pair<Long, Long> {
    val stamps = spec.series.flatMap { s -> s.points.map { it.timestamp } }
    return (stamps.min()) to (stamps.max())
}

/** The shared value domain of all series. */
private fun valueDomain(spec: ChartSpec): Pair<Double, Double> {
    val values = spec.series.flatMap { s -> s.points.map { it.value } }
    return values.min() to values.max()
}

/** Time-axis labels under a chart: first / middle / last of the time domain, UTC (the HourBars idiom). */
@Composable
private fun TimeLabels(spec: ChartSpec) {
    val (t0, t1) = timeDomain(spec)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatUtcTime(t0), color = Tet.Muted, style = MaterialTheme.typography.labelSmall)
        if (t1 > t0) Text(formatUtcTime((t0 + t1) / 2), color = Tet.Muted, style = MaterialTheme.typography.labelSmall)
        Text(formatUtcTime(t1), color = Tet.Muted, style = MaterialTheme.typography.labelSmall)
    }
}

/** Line chart: one polyline per series over time, points marked, the line broken where samples are missing. */
@Composable
private fun LineChart(spec: ChartSpec, summary: String) {
    val (t0, t1) = timeDomain(spec)
    val (lo, hi) = valueDomain(spec)
    Canvas(
        Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = summary },
    ) {
        val pad = 6.dp.toPx()
        val h = size.height - 2 * pad
        val span = hi - lo
        fun y(v: Double): Float =
            if (span == 0.0) size.height / 2 else pad + ((hi - v) / span * h).toFloat()
        fun x(ts: Long): Float =
            if (t1 > t0) pad + ((ts - t0).toFloat() / (t1 - t0) * (size.width - 2 * pad)) else size.width / 2
        drawLine(Tet.Line, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 2f)
        spec.series.forEachIndexed { si, s ->
            val color = chartColor(si)
            val step = s.stepSeconds
            for (i in s.points.indices) {
                val p = s.points[i]
                val px = x(p.timestamp)
                val py = y(p.value)
                if (i > 0) {
                    val prev = s.points[i - 1]
                    // A gap is a missing point, never 0: where the samples are further apart than the
                    // series' step, the line breaks instead of inventing values in between.
                    val gap = step > 0 && (p.timestamp - prev.timestamp) > step * 3 / 2
                    if (!gap) drawLine(color, Offset(x(prev.timestamp), y(prev.value)), Offset(px, py), 2.dp.toPx())
                }
                drawCircle(color, 3.dp.toPx(), Offset(px, py))
            }
        }
    }
    TimeLabels(spec)
}

/** Bar chart: one bar per point at its timestamp, drawn from the zero line; bars sit side by side when
 * several series share a timestamp. No bar where a point is missing. */
@Composable
private fun BarChart(spec: ChartSpec, summary: String) {
    val (t0, t1) = timeDomain(spec)
    val rawLo = spec.series.flatMap { s -> s.points.map { it.value } }.min()
    val rawHi = spec.series.flatMap { s -> s.points.map { it.value } }.max()
    val lo = minOf(rawLo, 0.0)
    val hi = maxOf(rawHi, 0.0)
    val stamps = spec.series.flatMap { s -> s.points.map { it.timestamp } }
    Canvas(
        Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = summary },
    ) {
        val pad = 6.dp.toPx()
        val h = size.height - 2 * pad
        val span = hi - lo
        fun y(v: Double): Float =
            if (span == 0.0) size.height - 1f else pad + ((hi - v) / span * h).toFloat()
        val zeroY = y(0.0)
        if (hi == lo) {
            // All zeros: just the baseline, as the usage graphs do for an empty series.
            drawLine(Tet.Line, Offset(0f, zeroY), Offset(size.width, zeroY), 2f)
            return@Canvas
        }
        drawLine(Tet.Line, Offset(0f, zeroY), Offset(size.width, zeroY), 2f)
        fun x(ts: Long): Float =
            if (t1 > t0) pad + ((ts - t0).toFloat() / (t1 - t0) * (size.width - 2 * pad)) else size.width / 2
        // Bar width from the series' step when known, else from the average spacing between points.
        val step = spec.series.map { it.stepSeconds }.filter { it > 0 }.minOrNull() ?: 0L
        val barW = when {
            step > 0 && t1 > t0 -> (size.width * step.toFloat() / (t1 - t0)).coerceIn(2f, 40f) * 0.7f
            else -> (size.width / maxOf(1, stamps.size)).coerceIn(2f, 40f) * 0.7f
        }
        val atTs = mutableMapOf<Long, Int>()
        spec.series.forEach { s -> s.points.forEach { p -> atTs[p.timestamp] = (atTs[p.timestamp] ?: 0) + 1 } }
        spec.series.forEachIndexed { si, s ->
            s.points.forEach { p ->
                val n = atTs[p.timestamp] ?: 1
                val groupW = barW * n + 2f * (n - 1)
                val x0 = x(p.timestamp) - groupW / 2 + si * (barW + 2f)
                val top = minOf(y(p.value), zeroY)
                val barH = Math.abs(y(p.value) - zeroY).coerceAtLeast(1f)
                drawRect(chartColor(si).copy(alpha = 0.85f), Offset(x0, top), Size(barW, barH))
            }
        }
    }
    TimeLabels(spec)
}

/**
 * Pie chart: one slice per series — the sum of the series' values. A sum over time is the only aggregate a
 * time series has without inventing one; the design's four kinds are kept, and this is flagged as the
 * loose end (a temperature curve does not really want a pie — the model is told so in the tool description).
 */
@Composable
private fun PieChart(spec: ChartSpec, summary: String) {
    val sums = spec.series.map { s -> s.points.sumOf { it.value } }
    val total = sums.sum()
    Canvas(
        Modifier.fillMaxWidth().height(160.dp).semantics { contentDescription = summary },
    ) {
        val side = size.minDimension - 8.dp.toPx()
        val left = (size.width - side) / 2
        val top = (size.height - side) / 2
        var start = -90f // twelve o'clock
        spec.series.forEachIndexed { i, s ->
            val sweep = (360.0 * sums[i] / total).toFloat()
            drawArc(chartColor(i), start, sweep, true, topLeft = Offset(left, top), size = Size(side, side))
            start += sweep
        }
    }
}

/** Table chart: one row per series with its values — text, not Canvas, so TalkBack reads it natively. */
@Composable
private fun TableChart(spec: ChartSpec) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        spec.series.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Text(
                    if (s.unit.isBlank()) s.name else "${s.name} (${s.unit})",
                    color = chartColor(i),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(130.dp),
                )
                Text(
                    s.points.joinToString("   ") { formatNumber(it.value) },
                    color = Tet.Ink,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** The legend: one swatch + a label per series; pie shows the slice sums, the rest the point counts. */
@Composable
private fun Legend(spec: ChartSpec) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        spec.series.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(10.dp)) { drawCircle(chartColor(i)) }
                Spacer(Modifier.width(4.dp))
                Text(legendLabel(spec, s), color = Tet.Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private fun legendLabel(spec: ChartSpec, s: ChartSeries): String {
    val unit = if (s.unit.isBlank()) "" else " (${s.unit})"
    val value = if (spec.kind == "pie") formatNumber(s.points.sumOf { it.value })
    else "${s.points.size} points"
    return "${s.name}$unit: $value"
}