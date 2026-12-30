package io.vogsphere.tetnic.wallet.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.CardMembership
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.KeyBalance
import io.vogsphere.tetnic.wallet.wallet.Speed

/** The tetnic writes "group" for the coin of its own group and "root" for that of the group above it. */
fun coinName(code: String) = when (code) { "group" -> "coins of this group"; "root", "TET" -> "coins of the root group"; else -> code }

/** What was loaded onto a key, what it used, and a bar of what is left. */
@Composable
fun MoneyCard(money: List<KeyBalance.Left>, cover: String?, modifier: Modifier = Modifier) = QuietCard(modifier.fillMaxWidth()) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconChip(TetIcons.Coins)
        Column(Modifier.weight(1f)) {
            Text("Currency on this key", color = Tet.Ink, style = Type.h)
            cover?.takeIf { it.startsWith("admin") || it.startsWith("free plan") }?.let { Text(if (it.startsWith("free plan")) "not used while the plan is free" else "an administrator pays only by a plan of their own", color = Tet.Muted, style = Type.small) }
        }
    }
    val some = money.filter { it.loaded.signum() > 0 || it.amount.signum() != 0 }
    if (some.isEmpty()) Text("Nothing was loaded onto it.", color = Tet.Muted, style = Type.small, modifier = Modifier.padding(top = 10.dp))
    some.forEach { v ->
        Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(Fmt.amount(v.amount, 4), color = if (v.part < 0.1f) Tet.Warn else Tet.Ink, style = Type.big)
                Text(coinName(v.currency) + " left", color = Tet.Muted, style = Type.small, modifier = Modifier.padding(bottom = 3.dp))
            }
            Meter(v.part, Modifier.fillMaxWidth(), if (v.part < 0.1f) Tet.Warn else Tet.chart[0])
            Row { Text("${Fmt.amount(v.used, 6)} used", color = Tet.Muted, style = Type.small, modifier = Modifier.weight(1f)); Text("${Fmt.amount(v.loaded, 2)} loaded", color = Tet.Muted, style = Type.small) }
        }
    }
}

/** The same in one line of a list: what is left, and a small bar. */
@Composable
fun MoneyLine(money: List<KeyBalance.Left>) {
    val v = money.filter { it.loaded.signum() > 0 }.maxByOrNull { it.amount } ?: return
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Meter(v.part, Modifier.width(54.dp), if (v.part < 0.1f) Tet.Warn else Tet.chart[0])
        Text("${Fmt.amount(v.amount, if (v.amount != v.loaded && Fmt.amount(v.amount, 2) == Fmt.amount(v.loaded, 2)) 4 else 2)} of ${Fmt.amount(v.loaded, 2)} left", color = Tet.Muted, style = Type.small, maxLines = 1)
    }
}

/** The plans a key has, with what is used of them, and the others there are. */
@Composable
fun PlanCards(b: KeyBalance) {
    // One scale for all plans, so that a longer bar is a higher price on every card.
    val most = KeyBalance.dearest(b.plans + b.offers)
    b.planSentence()?.let { Text(it, color = Tet.Ink, style = Type.body) }
    if (b.plans.isNotEmpty()) Tiles(b.plans.map { p -> { mod: Modifier -> PlanCard(p, if (b.coveredBy?.contains(p.id) == true) "in use" else "yours", mod, most) } }, least = 230, most = 2)
    if (b.offers.isNotEmpty()) {
        Text("Other plans", color = Tet.Ink, style = Type.h, modifier = Modifier.padding(top = 4.dp))
        Tiles(b.offers.map { p -> { mod: Modifier -> PlanCard(p, null, mod, most) } }, least = 230, most = 2)
        Text("An administrator of this tetnic puts a key on another plan.", color = Tet.Muted, style = Type.small)
    }
}

@Composable
internal fun PlanCard(p: KeyBalance.Plan, has: String?, modifier: Modifier, most: Double? = null, below: (@Composable () -> Unit)? = null) = QuietCard(modifier.fillMaxWidth()) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconChip(if (p.free) TetIcons.Endless else TetIcons.Plan, if (has != null) Tet.Green else Tet.Faint)
        Column(Modifier.weight(1f)) { Text(p.name, color = Tet.Ink, style = Type.h); if (p.about.isNotBlank()) Text(p.about, color = Tet.Muted, style = Type.small, maxLines = 2) }
        has?.let { Pill(it, kind = if (it == "in use") PillKind.Ok else PillKind.Quiet) }
    }
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(p.fee?.let { "${it.first} ${coinName(p.currency)}${every(it.second)}" } ?: if (p.free) "Nothing to pay" else "No fee, every call has its price", color = Tet.Ink, style = Type.body)
        if (p.included > 0) {
            val used = p.includedUsed ?: 0
            if (has != null) Meter((used.toDouble() / p.included).toFloat().coerceIn(0f, 1f), Modifier.fillMaxWidth(), if (used >= p.included * 0.9) Tet.Warn else Tet.chart[0])
            Text((if (has != null) "${shortNumber(used.toDouble())} of " else "") + "${shortNumber(p.included.toDouble())} tokens${every(p.includedEvery)} included", color = Tet.Muted, style = Type.small)
        }
        if (p.free) Text("A key on this plan never runs out.", color = Tet.Muted, style = Type.small)
        if (p.rates.any { it.read != null || it.written != null }) RateBars(p, most ?: KeyBalance.dearest(listOf(p)))
        else p.prices.forEach { Text(it, color = Tet.Muted, style = Type.small) }
        p.until?.let { Text("until $it", color = Tet.Muted, style = Type.small) }
        below?.invoke()
    }
}

/** What a plan asks for a million tokens, read and written, as two thin bars for each kind of use. The number stands beside its bar. */
@Composable
private fun RateBars(p: KeyBalance.Plan, most: Double) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    p.rates.forEach { r ->
        Text(r.what, color = Tet.Ink, style = Type.small)
        listOf(Triple("read", r.read, Tet.chart[0]), Triple("written", r.written, Tet.chart[1])).forEach { (name, v, color) ->
            if (v != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, color = Tet.Muted, style = Type.tiny, modifier = Modifier.width(50.dp), maxLines = 1)
                Meter(if (most > 0) (v.toDouble() / most).toFloat().coerceIn(0.02f, 1f) else 0f, Modifier.weight(1f), color)
                Text(Fmt.amount(v, 4), color = Tet.Ink, style = Type.small, maxLines = 1)
            }
        }
    }
    Text("${coinName(p.currency)} for a million tokens", color = Tet.Muted, style = Type.tiny)
}

private fun every(e: String) = when (e) { "", "once" -> ""; else -> " a $e" }

/** A speed: more digits than these are noise. */
fun rate(v: Double): String = if (v >= 10_000) shortNumber(v) else String.format(java.util.Locale.US, if (v >= 100) "%,.0f" else "%.1f", v).removeSuffix(".0")

/** How fast the models of the tetnic are: the basic figures everyone asks for first. */
@Composable
fun SpeedCard(all: List<Speed>, modifier: Modifier = Modifier) = QuietCard(modifier.fillMaxWidth()) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconChip(TetIcons.Gauge)
        Column { Text("Speed", color = Tet.Ink, style = Type.h); Text("the middle of the last 24 hours", color = Tet.Muted, style = Type.small) }
    }
    all.forEach { s ->
        Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (all.size > 1) Text(s.model, color = Tet.Muted, style = Type.small)
            Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                @Composable fun one(n: String, what: String) = Column { Text(n, color = Tet.Ink, style = Type.big); Text(what, color = Tet.Muted, style = Type.small) }
                one(s.read?.let { rate(it) } ?: "–", "read a second"); one(s.written?.let { rate(it) } ?: "–", "written a second")
                one(s.firstWordMs?.let { if (it < 1000) "${it.toInt()} ms" else "${shortNumber(it / 1000)} s" } ?: "–", "to the first word")
            }
        }
    }
}
