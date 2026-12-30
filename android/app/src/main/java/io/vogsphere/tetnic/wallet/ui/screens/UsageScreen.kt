package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import io.vogsphere.tetnic.wallet.ui.components.Segments
import io.vogsphere.tetnic.wallet.wallet.MethodUsage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.components.Column24
import io.vogsphere.tetnic.wallet.ui.components.HourColumns
import io.vogsphere.tetnic.wallet.ui.components.Meter
import io.vogsphere.tetnic.wallet.ui.components.PageHead
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.shortNumber
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.KeyBalance
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.TokenUsage
import io.vogsphere.tetnic.wallet.wallet.UsageClient
import io.vogsphere.tetnic.wallet.wallet.UsageJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One access key: its card, what it did in the last 24 hours, and which methods it called most. The numbers are the tetnic's
 * (`/user/self.json`, `/user/balance.json`); a tetnic of an older build has no list of methods, then that card is not there.
 */
@Composable
fun UsageScreen(entry: TetnicEntry, onBack: (() -> Unit)?, modifier: Modifier = Modifier.fillMaxSize()) {
    var usage by remember { mutableStateOf<TokenUsage?>(null) }
    var left by remember { mutableStateOf<KeyBalance?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var all by remember { mutableStateOf(false) }
    var span by rememberSaveable { mutableIntStateOf(0) }
    var loading by rememberSaveable { mutableStateOf(false) }
    var plansOpen by rememberSaveable { mutableStateOf(false) }

    // Read again when a load is over: the key holds more then.
    LaunchedEffect(entry.id, loading) {
        if (loading) return@LaunchedEffect
        try {
            val ask = UsageClient(entry.url, entry.token)
            usage = withContext(Dispatchers.IO) { UsageJson.parse(ask.self()) }
            left = withContext(Dispatchers.IO) { KeyBalance.parse(ask.balance()) }
        } catch (e: CancellationException) { throw e }
        catch (e: UsageClient.UsageException) { if (usage == null) error = if (e.status == 401) "This access key is not valid on this tetnic any more. Scan a new code." else "This tetnic does not tell what the key did." }
        catch (e: Exception) { if (usage == null) error = "This tetnic cannot be reached. Is the phone online?" }
    }

    if (loading) {
        androidx.activity.compose.BackHandler { loading = false }
        androidx.compose.foundation.layout.Box(modifier) { LoadKeyScreen(entry, usage?.name?.ifBlank { null } ?: "this access key") { loading = false } }
        return
    }
    val has = left
    if (plansOpen && has != null) {
        androidx.activity.compose.BackHandler { plansOpen = false }
        androidx.compose.foundation.layout.Box(modifier) { io.vogsphere.tetnic.wallet.ui.components.Page("Plans", "Access key of ${entry.tokenLabel}", { plansOpen = false }) { io.vogsphere.tetnic.wallet.ui.components.MoneyCard(has.left, has.coveredBy); io.vogsphere.tetnic.wallet.ui.components.PlanCards(has) } }
        return
    }
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PageHead(usage?.name?.ifBlank { null } ?: entry.tokenLabel, "Access key of ${entry.tokenLabel}", onBack)
        // Beside the list of cards (unfolded) the card is there already.
        val keySays = (usage?.name?.ifBlank { null } ?: entry.tokenLabel) + ", " +
            (left?.let { b -> shortNumber(b.left.fold(0.0) { a, x -> a + x.amount.toDouble() }) + " left" } ?: "balance unknown")
        if (onBack != null) KeyCard(entry, left, Modifier.widthIn(max = 420.dp).tour("keycard", says = keySays))
        // As in the concept: the wide button under the card. A key of another group is loaded at its home tetnic, not here.
        left?.takeIf { it.home == null }?.let { b -> Row(Modifier.widthIn(max = 420.dp).fillMaxWidth().tour("load", says = "Load" + if (b.plans.isNotEmpty() || b.offers.isNotEmpty()) ", Plans" else ""), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            io.vogsphere.tetnic.wallet.ui.components.MainButton("Load", Modifier.weight(1f)) { loading = true }
            if (b.plans.isNotEmpty() || b.offers.isNotEmpty()) SoftButton("Plans", Modifier.weight(1f)) { plansOpen = true }
        } }
        error?.let { Text(it, color = Tet.Down, style = Type.small) }
        val u = usage
        if (u == null) { if (error == null) Text("Reading what the key did…", color = Tet.Muted, style = Type.small); return@Column }
        // The tetnic counts by the hour for one day and keeps one sum of everything; those are the two views there are.
        val ever = u.allTime.takeIf { "tokens_in" in it && "tokens_out" in it && "calls" in it }
        val day = span == 0 || ever == null
        val shownTokens = (if (day) u.tokensIn.sum() + u.tokensOut.sum() else ever!!.getValue("tokens_in") + ever.getValue("tokens_out")).toDouble()
        val shownCalls = (if (day) u.calls.sum() else ever.getValue("calls")).toDouble()
        QuietCard(Modifier.fillMaxWidth().tour("figures", says = (if (day) "Last 24 hours: " else "All time: ") + shortNumber(shownTokens) + " tokens, " + shortNumber(shownCalls) + " calls")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (day) "Last 24 hours" else "All time", color = Tet.Ink, style = Type.h, modifier = Modifier.weight(1f))
                if (ever != null) Segments(listOf("24h", "All"), if (day) 0 else 1) { span = it }
            }
            Row(Modifier.padding(top = 12.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                Figure(if (day) u.tokensIn.sum() + u.tokensOut.sum() else ever!!.getValue("tokens_in") + ever.getValue("tokens_out"), "tokens")
                Figure(if (day) u.calls.sum() else ever!!.getValue("calls"), "calls")
                if (day) u.methods.filter { it.name.contains("memory", ignoreCase = true) && it.name.endsWith("_create") }.sumOf { it.calls }.let { if (it > 0) Figure(it, "memories written") }
            }
            if (!day) Text("The tetnic keeps the hours of the last day only.", color = Tet.Muted, style = Type.small)
            else if (u.calls.sum() == 0L && u.tokensIn.sum() + u.tokensOut.sum() == 0L) Text("This key was not used in the last 24 hours.", color = Tet.Muted, style = Type.small)
            else HourColumns(listOf(Column24("read", u.tokensIn, Tet.chart[0]), Column24("written", u.tokensOut, Tet.chart[1])), u.hours.map { localHour(it) }, Modifier.height(170.dp))
        }
        Column(Modifier.tour("week", says = "Tokens an hour, last 7 days")) { KeyWeek(entry) }
        left?.let { b -> if (b.home == null) { io.vogsphere.tetnic.wallet.ui.components.MoneyCard(b.left, b.coveredBy, Modifier.tour("money", says = "What is left on this key, and the plan that pays")) } }
        if (u.speeds.isNotEmpty()) io.vogsphere.tetnic.wallet.ui.components.SpeedCard(u.speeds, Modifier.tour("speed", says = "The middle of the last 24 hours"))
        val count = { m: MethodUsage -> if (day) m.calls else m.total }
        val methods = u.methods.filter { count(it) > 0 }.sortedByDescending(count)
        if (methods.isNotEmpty()) {
            RowsCard(if (all) methods else methods.take(6), Modifier.tour("methods", says = methods.joinToString("; ") { it.name }.take(160))) { m ->
                Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.name, color = Tet.Ink, style = Type.mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (day && m.failed > 0) Text("${m.failed} failed", color = Tet.Down, style = Type.small)
                    }
                    Meter(count(m).toFloat() / count(methods[0]), Modifier.width(90.dp))
                    Text(shortNumber(count(m).toDouble()), color = Tet.Ink, style = Type.h, textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
                }
            }
            if (methods.size > 6 && !all) SoftButton("All ${methods.size} methods", small = true) { all = true }
        }
    }
}

@Composable
private fun Figure(n: Long, what: String) = Column {
    Text(shortNumber(n.toDouble()), color = Tet.Ink, style = Type.big)
    Text(what, color = Tet.Muted, style = Type.small)
}

/** The tetnic counts in UTC hours ("2026-12-16T20"); people read the clock of their phone. */
internal fun localHour(utc: String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String = runCatching {
    "%02d".format(java.time.LocalDateTime.parse("$utc:00").atOffset(java.time.ZoneOffset.UTC).atZoneSameInstant(zone).hour)
}.getOrDefault(utc)
