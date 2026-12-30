package io.vogsphere.tetnic.wallet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.FleetWindow
import io.vogsphere.tetnic.wallet.wallet.MachineSum
import io.vogsphere.tetnic.wallet.wallet.Strip
import kotlin.math.max

/**
 * The graph panel of a view: one strip per ticked measure, all on ONE time axis, read by one finger.
 *
 * The drawing is thin; the decisions are in [StripMath] and tested there, because a page that looks right and is
 * wrong is the failure this design is full of. The rules it keeps: R3 colour belongs to the thing, not its rank, and
 * after seven machines the rest is drawn together as "others"; R1 a gap is never drawn as zero; two measures are
 * never drawn over each other with two scales, so every strip scales to its own values.
 */
fun stripColor(key: String?): Color = colorOf(key ?: StripMath.OTHERS)

private fun colorOf(key: String): Color =
        Color(android.graphics.Color.parseColor(if (key == StripMath.OTHERS) "#868E96" else key))

object StripMath
{
    /** R3: a machine keeps its colour while it is in the fleet; the eighth and later are "others". */
    val PALETTE = listOf(
            "#1FAE6A", "#9870F3", "#C98F00", "#D9527F", "#4492DC", "#E0672C", "#12A092")   // checked for this dark page, also for colour-blind eyes
    const val OTHERS = "others"

    fun colours(machines: List<MachineSum>, previous: Map<String, String> = emptyMap()): Map<String, String>
    {
        // R3: the colour belongs to the machine, not to its rank and not to the order the answers arrived in. The
        // assignment is kept on the phone (Claude, 2026-12-20: dealing by name order moves every colour when a
        // machine is added). A machine that is gone releases its colour; a new one takes the first free one.
        val hosts = machines.map { it.host }.sorted()
        val out = LinkedHashMap<String, String>()
        for (h in hosts) previous[h]?.let { if (it != OTHERS) out[h] = it }
        for (h in hosts)
        {
            if (out.containsKey(h)) continue
            val free = PALETTE.firstOrNull { c -> !out.containsValue(c) }
            out[h] = free ?: OTHERS
        }
        return out
    }

    /** With one machine the colour tells the measure: each graph has its own. With several it belongs to the machine. */
    fun measureColour(index: Int): String = PALETTE[index % PALETTE.size]

    /** The point under a finger at [x] of [width], or null when there is nothing to point at. */
    fun slotAt(x: Float, width: Float, slots: Int): Int? = if (slots <= 0 || width <= 0f) null else (x / width * slots).toInt().coerceIn(0, slots - 1)

    /** What a strip says about one moment: the sum of an activity, the highest of a hardware measure, or nothing where nobody answered. */
    fun valueAt(strip: Strip, slot: Int): Double? {
        val there = strip.parts.values.mapNotNull { it.getOrNull(slot) }
        return if (there.isEmpty()) null else if (stackedMeasure(strip.measure)) there.sum() else there.max()
    }

    /** A hardware measure is never stacked: seven cards at 80 °C must not make a bar of 560 (Claude, 12-20). */
    fun stackedMeasure(measure: String): Boolean =
            !(measure.startsWith("gpu/") || measure.startsWith("cpu/") || measure.startsWith("memory/") || measure.startsWith("disk/"))

    /** The scale of a line measure: the highest single value, never a sum. */
    fun lineScale(strip: Strip): Double =
            strip.parts.values.flatMap { it.filterNotNull() }.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0

    /**
     * The stacked segments of one slot, in colour order, each with the value it adds. A null (a gap, R1) yields no
     * segment at all: nothing is drawn, and the strip does not drop to zero for a machine nobody heard from.
     */
    fun stacked(strip: Strip, colours: Map<String, String>): List<List<Pair<String, Double>>> =
            (0 until strip.total.size).map { i ->
                val seen = LinkedHashMap<String, Double>()
                for ((machine, values) in strip.parts)
                {
                    val v = values.getOrNull(i) ?: continue          // R1: a gap adds nothing
                    val key = colours[machine] ?: OTHERS             // R3: the eighth machine joins "others"
                    seen[key] = (seen[key] ?: 0.0) + v
                }
                seen.entries.map { it.key to it.value }
            }

    /** The scale of one strip: its own highest value, never another measure's. */
    fun scaleOf(segments: List<List<Pair<String, Double>>>): Double
    {
        var top = 0.0
        for (slot in segments) top = max(top, slot.sumOf { it.second })
        return if (top <= 0.0) 1.0 else top
    }

    /** The points of a line measure, with nulls kept: a line breaks at a gap, it does not fall to zero (R1). */
    fun linePoints(values: List<Double?>, scale: Double, heightPx: Float): List<Offset?> =
            values.map { v -> v?.let { Offset(0f, heightPx - (it / scale).toFloat() * heightPx) } }

    /** The axis labels: the start of every bar, so all strips share the same ticks. */
    fun axisLabels(window: FleetWindow, every: Int): List<Long> =
            window.slots.filterIndexed { i, _ -> i % every == 0 }
}

/** One strip: its name, its stacked bars, and the line of the total above them. */
@Composable
fun StripRow(strip: Strip, colours: Map<String, String>, title: String = strip.measure, modifier: Modifier = Modifier, at: Int? = null, tall: Boolean = false, onAt: (Int?) -> Unit = {})
{
    val stackedMeasure = StripMath.stackedMeasure(strip.measure)
    val segments = StripMath.stacked(strip, colours)
    // Only activity is stacked. A hardware measure is one line per machine, scaled to the highest single value:
    // seven cards at 80 degrees must not draw a bar of 560 (Claude, 2026-12-20).
    val scale = if (stackedMeasure) StripMath.scaleOf(segments) else StripMath.lineScale(strip)
    val palette = colours.values.distinct().map { colorOf(it) }
    val nowAt by rememberUpdatedState(at)
    Column(modifier = modifier.fillMaxWidth())
    {
        // Its own highest value stands beside the name: each strip has its own scale (R4), so the height alone says nothing.
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween)
        {
            Text(title, color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val unit = when (strip.unit.trim().lowercase()) { "celsius", "c" -> "°C"; "percent" -> " %"; "gigabyte", "gb" -> " GB"; else -> "" }
            val here = at?.let { StripMath.valueAt(strip, it) }
            Text(if (at == null) "highest " + io.vogsphere.tetnic.wallet.wallet.Fleet.tokens(scale) + unit else here?.let { io.vogsphere.tetnic.wallet.wallet.Fleet.tokens(it) + unit } ?: "no answer",
                    color = if (at == null) Tet.Faint else Tet.Ink, style = Type.small, maxLines = 1)
        }
        val slots = segments.size
        Canvas(modifier = Modifier.fillMaxWidth().height(if (tall) 120.dp else 64.dp).testTag("strip ${strip.measure}")
                // sideways reads the graph; up and down still scrolls the page. A tap sets the line, a tap on it takes it away.
                .pointerInput(slots) { detectTapGestures { p -> val s = StripMath.slotAt(p.x, size.width.toFloat(), slots); onAt(if (s == nowAt) null else s) } }
                .pointerInput(slots) { detectHorizontalDragGestures { change, _ -> change.consume(); onAt(StripMath.slotAt(change.position.x, size.width.toFloat(), slots)) } })
        {
            val w = size.width
            val h = size.height
            val slotW = if (segments.isEmpty()) w else w / segments.size
            if (at != null) drawLine(Tet.Muted, Offset((at + 0.5f) * slotW, 0f), Offset((at + 0.5f) * slotW, h), strokeWidth = 2f)
            if (!stackedMeasure)
            {
                for ((machine, values) in strip.parts)
                {
                    val key = colours[machine] ?: StripMath.OTHERS
                    val c = colorOf(key)
                    var prev: Offset? = null
                    for ((i, v) in values.withIndex())
                    {
                        val point = if (v == null) null else Offset((i + 0.5f) * slotW, h - (v / scale).toFloat() * h)
                        if (point != null && prev != null)
                        {
                            if (strip.parts.size == 1) drawPath(Path().apply { moveTo(prev!!.x, h); lineTo(prev!!.x, prev!!.y); lineTo(point.x, point.y); lineTo(point.x, h); close() }, c.copy(alpha = 0.16f))
                            drawLine(c, prev, point, strokeWidth = 3f)
                        }
                        prev = point
                    }
                }
                return@Canvas
            }
            for ((i, slot) in segments.withIndex())
            {
                var y = h
                for ((key, v) in slot)
                {
                    val segH = (v / scale).toFloat() * h
                    val idx = palette.indexOf(Color(android.graphics.Color.parseColor(if (key == StripMath.OTHERS) "#868E96" else key)))
                    drawRect(color = if (idx >= 0) palette[idx] else Color.LightGray,
                            topLeft = Offset(i * slotW, y - segH),
                            size = Size(slotW * 0.86f, segH))
                    y -= segH
                }
            }
        }
    }
}

/** The panel: every ticked measure gets a strip, all on the same time axis, one under the other; the times stand below the last. */
@Composable
fun Strips(strips: List<Strip>, colours: Map<String, String>, window: FleetWindow, order: (String) -> Int? = { null }, title: (String) -> String)
{
    if (strips.isEmpty()) { Text("Choose what to see.", color = Tet.Muted, style = Type.small); return }
    var at by remember(window.from, window.to) { mutableStateOf<Int?>(null) }
    val one = colours.size == 1
    BoxWithConstraints { val beside = maxWidth >= 600.dp && strips.size > 1
    Column(verticalArrangement = Arrangement.spacedBy(12.dp))
    {
        val rows = strips.withIndex().toList().chunked(if (beside) 2 else 1)
        for (row in rows) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.dp))
        {
            for ((i, s) in row) StripRow(s, if (one) colours.mapValues { StripMath.measureColour(order(s.measure) ?: i) } else colours, title(s.measure), Modifier.weight(1f), at, beside) { at = it }
            if (beside && row.size == 1) Spacer(Modifier.weight(1f))
        }
        at?.let { i ->
            val t = window.from + (window.to - window.from) * i / maxOf(1, window.slots.size)
            Text(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", java.util.Locale.US).format(java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneId.systemDefault())), color = Tet.Ink, style = Type.small)
        }
        if (!beside) Axis(window) else Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) { for (k in 0..1) Column(Modifier.weight(1f)) { Axis(window) } }
    } }
}

@Composable
private fun Axis(window: FleetWindow)
{
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween)
        {
            val shown = java.time.format.DateTimeFormatter.ofPattern(if (window.to - window.from > 86_400) "d MMM" else "HH:mm", java.util.Locale.US)
            for (t in listOf(window.from, (window.from + window.to) / 2, window.to))
                Text(shown.format(java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneId.systemDefault())), color = Tet.Faint, style = Type.axis)
        }
}
