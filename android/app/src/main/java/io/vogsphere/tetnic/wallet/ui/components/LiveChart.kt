package io.vogsphere.tetnic.wallet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.LiveFeed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import kotlin.math.ceil

/** The feed as it is, and whether the line is open. [offered] is false on a tetnic that has no live stream. */
data class Watched(val feed: LiveFeed = LiveFeed(), val open: Boolean = false, val offered: Boolean = true)

/** Reads the live stream while the page is on the screen. A broken line is opened again after five seconds. */
@Composable
fun watchLive(id: String, token: String, ask: AdminClient): Watched {
    var got by remember(id, token) { mutableStateOf(Watched()) }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(id, token) {
        life.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (got.offered) {
                try {
                    coroutineScope {
                        var line: HttpURLConnection? = null
                        val reader = async(Dispatchers.IO) { ask.watch({ line = it }) { data -> if (isActive) got = Watched(got.feed.after(data), open = true) } }
                        // A read that waits does not see that the page was left: closing the line ends it.
                        try { if (!reader.await()) got = got.copy(offered = false) } finally { withContext(NonCancellable + Dispatchers.IO) { line?.disconnect() } }
                    }
                } catch (e: CancellationException) { got = got.copy(open = false); throw e } catch (e: Exception) { got = got.copy(open = false) }
                got = got.copy(open = false)
                if (got.offered) delay(5_000)
            }
        }
    }
    return got
}

/** The last two minutes, second by second, sliding to the left. [last] is the time of the newest second in the feed. */
@Composable
fun LiveCard(title: String, curves: List<Curve>, last: Long, open: Boolean, modifier: Modifier = Modifier, unit: String = "", top: Double? = null, show: (Double) -> String = { shortNumber(it) }) {
    val shown = curves.filter { c -> c.points.any { it.second != null } }
    if (shown.isEmpty()) return
    val ink = rememberTextMeasurer()
    // The newest second slides in during the second after it arrived, so the line moves instead of jumping.
    var since by remember { mutableLongStateOf(1000L) }
    LaunchedEffect(last) { val t0 = withFrameNanos { it }; since = 0; while (since < 1000) withFrameNanos { since = ((it - t0) / 1_000_000).coerceAtMost(1000) } }
    QuietCard(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Tet.Ink, style = Type.h, modifier = Modifier.weight(1f))
            Box(Modifier.size(8.dp).background(if (open) Tet.chart[0].copy(alpha = 1f - 0.6f * since / 1000f) else Tet.Faint, RoundedCornerShape(4.dp)))
            Text(if (open) " live" else " waiting", color = Tet.Muted, style = Type.small)
        }
        Row(Modifier.padding(top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            shown.forEach { c -> Column {
                // The value of the newest second; when that second has none, a dash and not an old number.
                Text(c.points.last().second?.let { show(it) + unit } ?: "–", color = Tet.Ink, style = Type.big)
                if (shown.size > 1) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(9.dp).background(c.color, RoundedCornerShape(3.dp))); Text(c.name, color = Tet.Muted, style = Type.small)
                }
            } }
        }
        val most = shown.maxOf { c -> c.points.maxOf { it.second ?: 0.0 } }
        val step = niceStep((top ?: most) / 3)
        val high = top ?: if (most <= 0) 1.0 else ceil(most / step) * step
        Canvas(Modifier.fillMaxWidth().height(110.dp).semantics { contentDescription = "$title, the last two minutes: " + shown.joinToString { c -> "${c.name} now ${c.points.last().second?.let(show) ?: "nothing"}$unit" } }) {
            val left = 44.dp.toPx(); val foot = 20.dp.toPx(); val head = 8.dp.toPx(); val right = 6.dp.toPx()
            val edge = last - 1000 + since
            fun x(t: Long) = size.width - right - (edge - t).toFloat() / LiveFeed.KEEP_MS * (size.width - left - right)
            fun y(v: Double) = head + ((high - v.coerceIn(0.0, high)) / high).toFloat() * (size.height - head - foot)
            generateSequence(0.0) { it + step }.takeWhile { it <= high + step / 1000 }.forEach { v ->
                drawLine(Tet.Line, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
                val t = ink.measure(show(v), Type.axis); drawText(t, Tet.Faint, Offset(left - 8.dp.toPx() - t.size.width, y(v) - t.size.height / 2f))
            }
            listOf("2 min ago" to 0f, "1 min" to 0.5f, "now" to 1f).forEach { (said, p) ->
                val t = ink.measure(said, Type.axis); drawText(t, Tet.Faint, Offset(left + p * (size.width - left) - t.size.width * p, size.height - t.size.height))
            }
            clipRect(left = left) {
                shown.forEach { c -> runs(c.points).forEach { run ->
                    if (run.size == 1) { drawCircle(c.color, 2.dp.toPx(), Offset(x(run[0].first), y(run[0].second))); return@forEach }
                    val line = Path().apply { run.forEachIndexed { i, (t, v) -> if (i == 0) moveTo(x(t), y(v)) else lineTo(x(t), y(v)) } }
                    if (shown.size == 1) drawPath(Path().apply { addPath(line); lineTo(x(run.last().first), y(0.0)); lineTo(x(run.first().first), y(0.0)); close() },
                        Brush.verticalGradient(listOf(c.color.copy(alpha = 0.35f), c.color.copy(alpha = 0f)), startY = head, endY = size.height - foot))
                    drawPath(line, c.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                } }
            }
        }
    }
}
