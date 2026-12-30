package io.vogsphere.tetnic.wallet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import kotlin.math.abs
import kotlin.math.ceil

/** One value over time: time in milliseconds, and the value, or null where nothing was measured. */
data class Curve(val name: String, val points: List<Pair<Long, Double?>>, val color: Color = Tet.chart[0])

/** The runs of points that belong together: a missing value or a hole of more than three steps breaks the line. */
fun runs(points: List<Pair<Long, Double?>>): List<List<Pair<Long, Double>>> {
    val steps = points.zipWithNext { a, b -> b.first - a.first }.sorted()
    val hole = (steps.getOrNull(steps.size / 2) ?: 0L) * 3
    val out = mutableListOf<MutableList<Pair<Long, Double>>>()
    var before: Long? = null
    for ((t, v) in points) {
        if (v == null) { before = null; continue }
        if (before == null || (hole > 0 && t - before > hole)) out += mutableListOf<Pair<Long, Double>>()
        out.last() += t to v; before = t
    }
    return out
}

/**
 * A card with one measure over time: its name, the newest value in big figures, the line. Hold or pull a finger along it to read
 * one moment. All [curves] share one scale that starts at 0 and ends at [top] if given.
 */
@Composable
fun TimeCard(title: String, curves: List<Curve>, modifier: Modifier = Modifier, unit: String = "", top: Double? = null, show: (Double) -> String = { shortNumber(it) }) {
    val shown = curves.filter { c -> c.points.any { it.second != null } }
    var held by remember { mutableStateOf<Float?>(null) }
    val ink = rememberTextMeasurer()
    val t0 = shown.minOfOrNull { it.points.first().first } ?: 0L
    val t1 = shown.maxOfOrNull { it.points.last().first } ?: 0L
    val span = t1 - t0
    val at = held?.let { t0 + (span * it).toLong() }
    /** What a curve says at the held moment, or last. */
    fun value(c: Curve) = if (at == null) c.points.lastOrNull { it.second != null }?.second else c.points.minByOrNull { abs(it.first - at) }?.second
    QuietCard(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(title, color = Tet.Ink, style = Type.h, modifier = Modifier.weight(1f))
            Text(if (at != null) clock(at, span) else "", color = Tet.Muted, style = Type.small)
        }
        if (shown.isEmpty()) { Text("Nothing measured in this time.", color = Tet.Muted, style = Type.small, modifier = Modifier.padding(top = 6.dp)); return@QuietCard }
        Row(Modifier.padding(top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            shown.forEach { c ->
                Column {
                    Text(value(c)?.let { show(it) + unit } ?: "–", color = Tet.Ink, style = Type.big)
                    if (shown.size > 1) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(9.dp).background(c.color, RoundedCornerShape(3.dp))); Text(c.name, color = Tet.Muted, style = Type.small)
                    }
                }
            }
        }
        val most = shown.maxOf { c -> c.points.maxOf { it.second ?: 0.0 } }
        val step = niceStep((top ?: most) / 3)
        val high = top ?: if (most <= 0) 1.0 else ceil(most / step) * step
        Canvas(Modifier.fillMaxWidth().height(120.dp)
            .semantics { contentDescription = "$title from ${clock(t0, span)} to ${clock(t1, span)}: " + shown.joinToString { c -> "${c.name} highest ${show(c.points.maxOf { it.second ?: 0.0 })}$unit, last ${c.points.last().second?.let(show) ?: "nothing"}$unit" } }
            .pointerInput(Unit) { detectTapGestures(onPress = { held = ((it.x - 44.dp.toPx()) / (size.width - 44.dp.toPx())).coerceIn(0f, 1f); tryAwaitRelease(); held = null }) }
            .pointerInput(Unit) { detectHorizontalDragGestures(onDragEnd = { held = null }, onDragCancel = { held = null }) { ch, _ -> held = ((ch.position.x - 44.dp.toPx()) / (size.width - 44.dp.toPx())).coerceIn(0f, 1f) } }) {
            val left = 44.dp.toPx(); val foot = 20.dp.toPx(); val head = 8.dp.toPx(); val right = 5.dp.toPx()
            fun x(t: Long) = left + (if (span > 0) (t - t0).toFloat() / span else 1f) * (size.width - left - right)
            fun y(v: Double) = head + ((high - v.coerceIn(0.0, high)) / high).toFloat() * (size.height - head - foot)
            generateSequence(0.0) { it + step }.takeWhile { it <= high + step / 1000 }.forEach { v ->
                drawLine(Tet.Line, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
                val t = ink.measure(show(v), Type.axis); drawText(t, Tet.Faint, Offset(left - 8.dp.toPx() - t.size.width, y(v) - t.size.height / 2f))
            }
            // The middle is left out where it would repeat its neighbour.
            if (span > 0) listOf(0f, 1f, 0.5f).map { p -> p to clock(t0 + (span * p).toLong(), span) }.distinctBy { it.second }.forEach { (p, said) ->
                val t = ink.measure(said, Type.axis)
                drawText(t, Tet.Faint, Offset((left + p * (size.width - left) - t.size.width * p), size.height - t.size.height))
            }
            at?.let { drawLine(Tet.Muted, Offset(x(it), head), Offset(x(it), size.height - foot), 1.dp.toPx()) }
            shown.forEach { c ->
                runs(c.points).forEach { run ->
                    if (run.size == 1) { drawCircle(c.color, 3.dp.toPx(), Offset(x(run[0].first), y(run[0].second))); return@forEach }
                    val line = Path().apply { run.forEachIndexed { i, (t, v) -> if (i == 0) moveTo(x(t), y(v)) else lineTo(x(t), y(v)) } }
                    if (shown.size == 1) drawPath(Path().apply { addPath(line); lineTo(x(run.last().first), y(0.0)); lineTo(x(run.first().first), y(0.0)); close() }, c.color.copy(alpha = 0.10f))
                    drawPath(line, c.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                val dot = if (at == null) c.points.lastOrNull { it.second != null } else c.points.minByOrNull { abs(it.first - at) }
                dot?.second?.let { v -> val o = Offset(x(dot.first), y(v)); drawCircle(Tet.Card, 6.dp.toPx(), o); drawCircle(c.color, 4.dp.toPx(), o) }
            }
        }
    }
}
