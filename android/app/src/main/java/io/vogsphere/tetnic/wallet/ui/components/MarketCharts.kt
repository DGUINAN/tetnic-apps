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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.model.Book
import io.vogsphere.tetnic.wallet.model.BookLevel
import io.vogsphere.tetnic.wallet.model.Candle
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Candles put together so that about [bars] are left; each one covers the same number of the given ones, the newest whole. */
fun joinCandles(c: List<Candle>, bars: Int): List<Candle> {
    if (bars < 1 || c.size <= bars) return c
    val n = ceil(c.size / bars.toDouble()).toInt()
    return c.drop(c.size % n).chunked(n).map { g ->
        Candle(g.first().timeMs, g.first().open, g.maxOf { it.high }, g.minOf { it.low }, g.last().close,
               g.fold(BigDecimal.ZERO) { a, x -> a + x.volume }, g.sumOf { it.trades })
    }
}

/** Figures after the point that a price of this size and this range needs: four that differ, at most ten. */
fun priceDigits(lo: Double, hi: Double): Int {
    val span = hi - lo
    if (!(span > 0)) return if (hi > 0) (3 - floor(log10(hi)).toInt()).coerceIn(0, 10) else 2
    return (1 - floor(log10(span)).toInt() + 1).coerceIn(0, 10)
}

/** 1,284 · 41.2K · 1.2M, as in the prototype. */
fun shortNumber(v: Double): String {
    val a = abs(v)
    fun one(x: Double, unit: String) = String.format(Locale.US, if (x >= 100) "%.0f" else "%.1f", x).removeSuffix(".0") + unit
    return when {
        a >= 1e9 -> one(v / 1e9, "B"); a >= 1e6 -> one(v / 1e6, "M"); a >= 1e4 -> one(v / 1e3, "K")
        // Below one, two figures that count: 0.025 must not read 0.03 next to 0.05.
        a > 0 && a < 1 -> Fmt.amount(BigDecimal.valueOf(v), (1 - floor(log10(a)).toInt()).coerceAtMost(8))
        else -> Fmt.amount(BigDecimal.valueOf(v), 2)
    }
}

internal fun clock(ms: Long, spanMs: Long) =
    SimpleDateFormat(if (spanMs > 2 * 86_400_000L) "d MMM" else "HH:mm", Locale.US).format(Date(ms))

/**
 * Prices over time as candles with the volume below (kit.js candles), or as one line. The last price has its own tag on the
 * right. Hold or pull a finger along it to read one candle.
 */
@Composable
fun PriceChart(candles: List<Candle>, asLine: Boolean, modifier: Modifier = Modifier) {
    val ink = rememberTextMeasurer()
    var held by remember(candles) { mutableStateOf<Int?>(null) }
    var axis by remember { mutableStateOf(1f) }
    if (candles.size < 2) { Box(modifier, contentAlignment = Alignment.Center) { Text("No trades in this time.", color = Tet.Muted, style = Type.small) }; return }
    val hi = candles.maxOf { it.high.toDouble() }; val lo = candles.minOf { it.low.toDouble() }
    val digits = priceDigits(lo, hi)
    fun price(v: Double) = String.format(Locale.US, "%,.${digits}f", v)
    val span = candles.last().timeMs - candles.first().timeMs
    Column(modifier) {
        Canvas(
            Modifier.fillMaxWidth().weight(1f)
                .semantics { contentDescription = "Prices from ${clock(candles.first().timeMs, span)} to ${clock(candles.last().timeMs, span)}: " +
                        "lowest ${price(lo)}, highest ${price(hi)}, last ${price(candles.last().close.toDouble())}" }
                .pointerInput(candles) { detectTapGestures(onPress = { held = (it.x / (size.width - axis) * candles.size).toInt().coerceIn(candles.indices); tryAwaitRelease(); held = null }) }
                .pointerInput(candles) { detectHorizontalDragGestures(onDragEnd = { held = null }, onDragCancel = { held = null }) { ch, _ ->
                    held = (ch.position.x / (size.width - axis) * candles.size).toInt().coerceIn(candles.indices) } },
        ) {
            val tagStyle = Type.axis.copy(color = Tet.Bg)
            axis = ink.measure(price(hi), Type.axis).size.width + 16.dp.toPx()
            val w = size.width - axis; val top = 8.dp.toPx(); val foot = 22.dp.toPx(); val vol = 46.dp.toPx()
            val priceBottom = size.height - foot - vol - 8.dp.toPx()
            val bar = w / candles.size; val body = minOf(12.dp.toPx(), bar * 0.64f)
            val range = (hi - lo).takeIf { it > 0 } ?: 1.0
            fun y(v: Double) = top + ((hi - v) / range).toFloat() * (priceBottom - top)
            fun x(i: Int) = i * bar + bar / 2
            val last = candles.last().close.toDouble()
            for (i in 0..4) {
                val v = hi - (hi - lo) * i / 4
                drawLine(Tet.Line, Offset(0f, y(v)), Offset(w, y(v)), 1.dp.toPx())
                if (abs(y(v) - y(last)) > 15.dp.toPx()) label(ink, price(v), Offset(w + 8.dp.toPx(), y(v)))
            }
            val most = candles.maxOf { it.volume.toDouble() }.takeIf { it > 0 } ?: 1.0
            val every = maxOf(1, ceil(candles.size / 5.0).toInt())
            candles.forEachIndexed { i, c ->
                val o = c.open.toDouble(); val cl = c.close.toDouble(); val color = if (cl >= o) Tet.Up else Tet.Down
                if (!asLine) {
                    drawLine(color, Offset(x(i), y(c.high.toDouble())), Offset(x(i), y(c.low.toDouble())), 1.3f.dp.toPx())
                    drawRoundRect(color, Offset(x(i) - body / 2, y(maxOf(o, cl))), Size(body, maxOf(1.5f.dp.toPx(), abs(y(o) - y(cl)))), CornerRadius(1.5f.dp.toPx()))
                }
                val vh = (c.volume.toDouble() / most).toFloat() * vol
                drawRoundRect(color.copy(alpha = 0.35f), Offset(x(i) - body / 2, size.height - foot - vh), Size(body, vh), CornerRadius(1.5f.dp.toPx()))
                if (i % every == every / 2) {
                    val t = ink.measure(clock(c.timeMs, span), Type.axis)
                    drawText(t, Tet.Faint, Offset((x(i) - t.size.width / 2f).coerceIn(0f, w - t.size.width), size.height - t.size.height))
                }
            }
            if (asLine) {
                val up = last >= candles.first().open.toDouble(); val color = if (up) Tet.Up else Tet.Down
                val path = Path().apply { candles.forEachIndexed { i, c -> val p = Offset(x(i), y(c.close.toDouble())); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
                val under = Path().apply { addPath(path); lineTo(x(candles.lastIndex), priceBottom); lineTo(x(0), priceBottom); close() }
                drawPath(under, color.copy(alpha = 0.12f))
                drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            drawLine(Tet.Muted, Offset(0f, y(last)), Offset(w, y(last)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())))
            drawRoundRect(Tet.Ink, Offset(w + 3.dp.toPx(), y(last) - 11.dp.toPx()), Size(axis - 3.dp.toPx(), 22.dp.toPx()), CornerRadius(7.dp.toPx()))
            label(ink, price(last), Offset(w + 8.dp.toPx(), y(last)), tagStyle.color)
            held?.let { drawLine(Tet.Muted.copy(alpha = 0.6f), Offset(x(it), top), Offset(x(it), size.height - foot), 1.dp.toPx()) }
        }
        val c = held?.let { candles.getOrNull(it) }
        Text(if (c == null) " " else "${clock(c.timeMs, 0)}   open ${price(c.open.toDouble())}   close ${price(c.close.toDouble())}   vol ${shortNumber(c.volume.toDouble())}",
             color = Tet.Muted, style = Type.axis, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}

private fun DrawScope.label(m: TextMeasurer, text: String, at: Offset, color: Color = Tet.Faint) {
    val t = m.measure(text, Type.axis)
    drawText(t, color, Offset(at.x, at.y - t.size.height / 2f))
}

/** One series of [HourColumns]. */
data class Column24(val name: String, val values: List<Long>, val color: Color)

/** Parts of one whole by the hour, one on top of the other (kit.js bars), with a legend. */
@Composable
fun HourColumns(series: List<Column24>, hours: List<String>, modifier: Modifier = Modifier) {
    val ink = rememberTextMeasurer()
    val n = minOf(hours.size, series.minOfOrNull { it.values.size } ?: 0)
    if (n == 0) return
    val most = (0 until n).maxOf { i -> series.sumOf { it.values[i] } }.toDouble()
    val step = niceStep(most / 4)
    val top = if (most <= 0) 1.0 else ceil(most / step) * step
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(modifier.fillMaxWidth().semantics { contentDescription = series.joinToString { "${it.name} ${shortNumber(it.values.sum().toDouble())}" } + " in $n hours" }) {
            val left = 44.dp.toPx(); val foot = 24.dp.toPx(); val head = 10.dp.toPx()
            fun y(v: Double) = head + ((top - v) / top).toFloat() * (size.height - head - foot)
            if (most > 0) generateSequence(0.0) { it + step }.takeWhile { it <= top + step / 1000 }.forEach { v ->
                drawLine(Tet.Line, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
                val t = ink.measure(shortNumber(v), Type.axis)
                drawText(t, Tet.Faint, Offset(left - 8.dp.toPx() - t.size.width, y(v) - t.size.height / 2f))
            } else drawLine(Tet.Line, Offset(left, y(0.0)), Offset(size.width, y(0.0)), 1.dp.toPx())
            val slot = (size.width - left) / n; val width = minOf(22.dp.toPx(), slot * 0.68f); val gap = 2.dp.toPx()
            for (i in 0 until n) {
                var base = 0.0
                val x = left + i * slot + (slot - width) / 2
                val shown = series.filter { it.values[i] > 0 }
                shown.forEachIndexed { k, s ->
                    val a = y(base); base += s.values[i]; val b = y(base)
                    val h = maxOf(1.5f.dp.toPx(), a - b - if (k > 0) gap else 0f)
                    val round = if (k == shown.lastIndex) CornerRadius(minOf(4.dp.toPx(), h)) else CornerRadius.Zero
                    val bar = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(x, b, x + width, b + h, round, round, CornerRadius.Zero, CornerRadius.Zero)) }
                    drawPath(bar, s.color)
                }
                if (i % 4 == 0) {
                    val t = ink.measure(hours[i].takeLast(2), Type.axis)
                    drawText(t, Tet.Faint, Offset(x + width / 2 - t.size.width / 2f, size.height - t.size.height))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            series.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.size(9.dp).background(s.color, RoundedCornerShape(3.dp)))
                    Text(s.name, color = Tet.Muted, style = Type.small)
                }
            }
        }
    }
}

/** 1, 2, 2.5 or 5 times a power of ten, not below [v]. */
fun niceStep(v: Double): Double {
    if (!(v > 0)) return 1.0
    val p = 10.0.pow(floor(log10(v)))
    return listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * p >= v - p * 1e-9 } * p
}

/** Who buys on the left, who sells on the right; the bar behind a row is its amount against the largest shown. */
@Composable
fun BookRows(book: Book, rows: Int, modifier: Modifier = Modifier) {
    // All prices with the same number of figures, so the points stand below each other.
    val digits = (book.bids.take(rows) + book.asks.take(rows)).maxOfOrNull { it.price.stripTrailingZeros().scale() }?.coerceIn(0, 10) ?: 0
    val bids = book.bids.take(rows); val asks = book.asks.take(rows)
    val most = (bids + asks).maxOfOrNull { it.qty.toDouble() }?.takeIf { it > 0 } ?: return
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) { bids.forEach { BookRow(it, most, digits, buys = true) } }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) { asks.forEach { BookRow(it, most, digits, buys = false) } }
    }
}

@Composable
private fun BookRow(l: BookLevel, most: Double, digits: Int, buys: Boolean) {
    val color = if (buys) Tet.Up else Tet.Down
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).drawBehind {
        val w = size.width * (l.qty.toDouble() / most).toFloat()
        drawRect(color.copy(alpha = 0.13f), Offset(if (buys) size.width - w else 0f, 0f), Size(w, size.height))
    }.padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        val qty = @Composable { Text(shortNumber(l.qty.toDouble()), color = Tet.Muted, style = Type.small, maxLines = 1) }
        val price = @Composable { Text(String.format(Locale.US, "%,.${digits}f", l.price), color = color, style = Type.small, maxLines = 1) }
        if (buys) { qty(); price() } else { price(); qty() }
    }
}
