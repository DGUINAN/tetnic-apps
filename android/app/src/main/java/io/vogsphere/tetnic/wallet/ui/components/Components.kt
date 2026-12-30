package io.vogsphere.tetnic.wallet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.vogsphere.tetnic.wallet.model.Currency
import io.vogsphere.tetnic.wallet.model.CurrencyId
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * M-33 (Claude, 2026-12-16, fix 2): the one card a screen is about — the prototype's .card.lit. Dark
 * surface, light only in the corners (kit.css --glow: a radial at the top-right and one at the left),
 * and a 1.5px gradient rim. Not a green wash over the whole card.
 */
@Composable
fun GlowCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .clip(shape)
            .drawBehind { drawRect(Tet.Card); glow() }
            .border(1.5.dp, Tet.Rim, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp)
    ) { content() }
}

/**
 * M-33 (Claude, 2026-12-16, correction C): the quiet card — the prototype's .card: surface, a thin
 * line border, rounded 22. Only the one card a screen is about may glow (GlowCard); all others quiet.
 */
@Composable
fun QuietCard(
    modifier: Modifier = Modifier,
    contentPadding: Modifier = Modifier.padding(16.dp),
    content: @Composable () -> Unit,
) {
    Column(
        modifier.clip(RoundedCornerShape(22.dp)).background(Tet.Card)
            .border(1.dp, Tet.Line, RoundedCornerShape(22.dp))
            .then(contentPadding)
    ) { content() }
}

/** M-33: one part of the wallet ring — an asset's share of the balance, with its chart colour. */
data class RingPart(val label: String, val value: BigDecimal, val color: Color)

/** Parts of a whole on a ring with something in the middle (kit.js ring): 212 wide, 15 thick, round ends, 5 between the parts. */
@Composable
fun Ring(parts: List<RingPart>, size: Dp = 212.dp, middle: @Composable ColumnScope.() -> Unit) =
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val s = this.size.width / 212f
            val w = 15f * s
            val r = 96.5f * s
            val gap = 5f * s
            val c = center
            val around = 2f * Math.PI.toFloat() * r
            drawCircle(Tet.CardHi, r, c, style = Stroke(w))
            val sum = parts.sumOf { it.value.toDouble() }
            if (sum > 0) {
                var o = 0f
                parts.filter { it.value.signum() > 0 }.forEach { p ->
                    val l = (p.value.toDouble() / sum * around).toFloat()
                    val d = maxOf(1f, l - gap - w)
                    drawArc(p.color, -90f + (o + (gap + w) / 2f) / around * 360f, d / around * 360f, false,
                            Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(w, cap = StrokeCap.Round))
                    o += l
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = middle)
    }

/**
 * M-33 (Claude, 2026-12-16, correction F + the prototype's .acts): one quiet button — surface, thin
 * line border, rounded 20, a mint icon over a bold label. No green frame on any of them; every button
 * does something real.
 */
@Composable
fun PadButton(label: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(Tet.Card)
            .border(1.dp, Tet.Line, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(top = 13.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = Tet.Green, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, color = Tet.Ink, style = Type.tiny, maxLines = 1, softWrap = false)
    }
}

/**
 * APP-R3: a tetnic currency is shown as SYMBOL + short keychain root hash, with a mark that says whether the name
 * is verified. Two currencies with the same name therefore never look the same.
 */
@Composable
fun CurrencyBadge(symbol: String, id: CurrencyId?, currency: Currency?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Tet.CardHi), contentAlignment = Alignment.Center) {
            Text(symbol.take(3), color = Tet.Lime, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(currency?.name ?: symbol, style = MaterialTheme.typography.titleMedium, color = Tet.Ink)
            if (id != null) Text((if (currency?.verified == true) "✓ " else "unverified · ") + id.short(),
                                 style = MaterialTheme.typography.labelSmall,
                                 color = if (currency?.verified == true) Tet.Green else Tet.Warn)
        }
    }
}

@Composable
fun SectionTitle(text: String) =
    Text(text.uppercase(), color = Tet.Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(vertical = 8.dp))

@Composable
fun Spread(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, content = content)

/**
 * M-33 (Claude, 2026-12-16, correction G): the prototype's group emblem (app.js `emblem`) — an
 * accent-soft disc, an accent ring, five seats of one group, one of them lime. The group's picture in
 * the header, drawn the same way the prototype draws it.
 */
@Composable
fun GroupEmblem(modifier: Modifier = Modifier.size(38.dp)) {
    Canvas(modifier) {
        val s = size.minDimension / 40f
        val c = Offset(size.minDimension / 2, size.minDimension / 2)
        drawCircle(Tet.AccentSoft, 18f * s, c)
        drawCircle(Tet.Green, 11.5f * s, c, style = Stroke(1.5f * s))
        for (i in 0 until 5) {
            val a = -1.5708 + i * 1.2566
            drawCircle(
                if (i == 3) Tet.Lime else Tet.Green, 3f * s,
                Offset(c.x + 11.5f * s * cos(a).toFloat(), c.y + 11.5f * s * sin(a).toFloat()),
            )
        }
    }
}

/** color-mix(in srgb, a t%, b) — how the prototype mixes the chip colours (kit.css .coin). */
fun mix(a: Color, b: Color, t: Float): Color = Color(
    a.red * t + b.red * (1f - t), a.green * t + b.green * (1f - t), a.blue * t + b.blue * (1f - t),
)

/**
 * M-33: the prototype's coin chip (kit.css .coin) — 42px, rounded 13, the coin's colour mixed 18%
 * into the surface, its letters in the colour mixed 70% into the ink.
 */
@Composable
fun CoinChip(symbol: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(mix(color, Tet.Card, 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, color = mix(color, Tet.Ink, 0.70f), fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

object Fmt {
    private val php = NumberFormat.getCurrencyInstance(Locale.Builder().setLanguage("en").setRegion("PH").build())
    // M-33 (Claude, 2026-12-16, fix 4): the same number style everywhere — amounts get thousands
    // separators (13,830, not 13830), as in the prototype.
    private val grouped = NumberFormat.getNumberInstance(Locale.US).apply {
        isGroupingUsed = true
        maximumFractionDigits = 20
    }
    fun php(v: BigDecimal): String = php.format(v)
    fun amount(v: BigDecimal?, max: Int = 8): String {
        if (v == null) return "—"
        val scaled = v.setScale(max.coerceAtMost(maxOf(v.scale(), 0)), RoundingMode.HALF_EVEN).stripTrailingZeros()
        return grouped.format(scaled)
    }
    fun pct(v: Double?): String = v?.let { (if (it >= 0) "+" else "") + String.format(Locale.US, "%.2f%%", it) } ?: "—"
}
