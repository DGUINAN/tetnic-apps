package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.data.FleetState
import io.vogsphere.tetnic.wallet.data.FleetTarget
import io.vogsphere.tetnic.wallet.data.KeyState
import io.vogsphere.tetnic.wallet.data.SeriesFetcher
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.Segments
import io.vogsphere.tetnic.wallet.ui.components.StripMath
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.components.Strips
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.stripColor
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.Fleet
import io.vogsphere.tetnic.wallet.wallet.FleetRange
import io.vogsphere.tetnic.wallet.wallet.FleetSummary
import io.vogsphere.tetnic.wallet.wallet.FleetWindow
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import kotlinx.coroutines.launch
import java.net.URI

/**
 * The machines a person administers, as the fleet page asks them.
 *
 * Pure, so it is testable: a host is the host name in the address (T1 — five members on amd5900 are one machine),
 * the group is the chain root the entry belongs to, and a key with no administrator right on that tetnic is not
 * asked at all. Each entry keeps its own token: the app asks every tetnic with the key that belongs to it (R6), and
 * the sums are made on the phone.
 */
fun fleetTargets(entries: List<TetnicEntry>, adminEntryIds: Set<String>): List<FleetTarget> =
        entries.mapNotNull { e ->
            val host = runCatching { URI(e.url).host }.getOrNull()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            FleetTarget(
                    entry = e.id,
                    url = e.url,
                    token = e.token,
                    name = e.tokenLabel.ifBlank { e.id },
                    group = e.keychainRoot.take(16),
                    host = host,
                    admin = e.id in adminEntryIds)
        }

/** The measures the page can draw, in the order they are offered. Names are the member's own curve names. */
val FLEET_MEASURES = listOf(
        "live/tokens_in" to "tokens handled",
        "live/calls" to "calls",
        "gpu/0/temperature" to "card temperature",
        "cpu/utilization" to "processor",
        "disk/free" to "disk free")

@Composable
fun MyMachinesScreen(entries: List<TetnicEntry>, adminEntryIds: Set<String>, onOpenTetnic: (String) -> Unit, modifier: Modifier = Modifier,
                     others: List<Pair<TetnicEntry, KeyState>> = emptyList(), rights: Map<String, io.vogsphere.tetnic.wallet.wallet.Rights> = emptyMap(), onOther: (String) -> Unit = {}, onAsk: () -> Unit = {})
{
    val scope = rememberCoroutineScope()
    val state = remember {
        FleetState(SeriesFetcher { t, w -> AdminClient(t.url, t.token, 8_000).recordedWindow(w.from, w.to, w.step) })
    }
    var range by remember { mutableStateOf(FleetRange.TwentyFourHours) }
    var ticked by remember { mutableStateOf(setOf("live/tokens_in", "gpu/0/temperature")) }
    val targets = fleetTargets(entries, adminEntryIds)

    // Refresh while the page is open, every 60 seconds: the member's store writes one row a minute. Nothing runs in
    // the background, and one slow machine never holds up the page (R7).
    DisposableEffect(range, targets.map { it.entry to it.admin }, others.map { it.second })
    {
        val job = scope.launch {
            while (true) {
                state.refresh(targets, range, System.currentTimeMillis() / 1000)
                if (others.any { it.second == KeyState.Silent }) onAsk()   // a tetnic that comes back is shown without a restart of the app
                kotlinx.coroutines.delay(60_000)
            }
        }
        onDispose { job.cancel() }
    }

    val summary = state.summary
    Column(modifier.widthIn(max = io.vogsphere.tetnic.wallet.ui.PAGE_MOST.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp))
    {
        Box(Modifier.tour("range", range.label)) { Segments(FleetRange.entries.map { it.label }, FleetRange.entries.indexOf(range)) { range = FleetRange.entries[it] } }
        val window = state.window
        if (summary == null || window == null)
            Text(if (targets.isEmpty()) "No tetnic here lets you see its machines." else "Asking ${targets.filter { it.admin }.map { it.host }.distinct().size} machines…", color = Tet.Muted, style = Type.small)
        else MachinesBody(summary, window, range.label, ticked, { c -> ticked = if (c in ticked) ticked - c else ticked + c }, onOpenTetnic)
        OtherTetnics(others, rights, onOther)
    }
}

/** Every other tetnic of this phone, with what its key is there: none is left out in silence. */
@Composable
fun OtherTetnics(others: List<Pair<TetnicEntry, KeyState>>, rights: Map<String, io.vogsphere.tetnic.wallet.wallet.Rights>, onOpen: (String) -> Unit)
{
    if (others.isEmpty()) return
    Text("Your other tetnics", color = Tet.Ink, style = Type.h)
    Box(Modifier.tour("others", "${others.size}")) { RowsCard(others) { (e, state) ->
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(e.id) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp))
        {
            Column(Modifier.weight(1f))
            {
                Text(e.tokenLabel.ifBlank { shortHost(runCatching { URI(e.url).host }.getOrNull() ?: e.url) }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(when (state) {
                    KeyState.Ordinary -> "Your key here is not an administrator's. Tap to change that."
                    KeyState.Refused -> "Does not take this key any more. Tap to choose another."
                    KeyState.Silent -> "Did not answer. Asked again every minute."
                    KeyState.NoKey -> "No access key yet. Tap to get one."
                    KeyState.Asking, KeyState.Admin -> "Asking…"
                }, color = if (state == KeyState.Refused || state == KeyState.Silent) Tet.Warn else Tet.Muted, style = Type.small)
            }
            if (state == KeyState.Ordinary) for (r in rights[e.id]?.roles.orEmpty().sorted().take(2)) RoleBadge(r)
        }
    } }
}

/** "server-1" of "server-1.example-net.ts.net"; an address made of numbers stays whole. */
fun shortHost(host: String): String = if (host.all { it.isDigit() || it == '.' || it == ':' }) host else host.substringBefore('.')

/** What the page shows once the machines have answered. The picture test draws exactly this, not a drawing made for the camera. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MachinesBody(summary: FleetSummary, window: FleetWindow, over: String, ticked: Set<String>, onTick: (String) -> Unit, onOpenTetnic: (String) -> Unit)
{
    val colours = StripMath.colours(summary.machines)
    val urgent = Fleet.attention(summary)
    // 1. the most urgent thing, named; a quiet word when there is none.
    if (urgent != null) Text("${urgent.machine}: ${urgent.words}", color = if (urgent.severity == "problem") Tet.Down else Tet.Warn, style = Type.h,
            modifier = Modifier.tour("status", "${urgent.machine}: ${urgent.words}"))
    else Text("All well.", color = Tet.Green, style = Type.h, modifier = Modifier.tour("status", "All well."))
    // 2. the numbers; they go to the next line where the phone is narrow.
    val figures = listOf(
            (if (summary.missing.isEmpty()) "${summary.counted}" else "${summary.counted} of ${summary.total}") to (if (summary.total == 1) "machine" else "machines"),
            Fleet.tokens(summary.machines.sumOf { it.tokensHandled }) to "tokens handled, $over",
            (summary.machines.mapNotNull { it.nowTemperatureC }.maxOrNull()?.let { "${it.toInt()}°C" } ?: "–") to "hottest card")
    Box(Modifier.tour("numbers", figures.joinToString { "${it.first} ${it.second}" })) { Figures(figures) }
    // 3. one strip per chosen measure, all on one time axis.
    FlowRow(Modifier.tour("measures"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp))
    {
        for ((i, measure) in FLEET_MEASURES.withIndex())
        {
            val (curve, label) = measure
            val on = curve in ticked
            // with one machine the button has the colour of its graph
            val c = if (colours.size == 1) stripColor(StripMath.measureColour(i)) else Tet.Green
            Text(label, color = if (on) c else Tet.Muted, style = Type.small, modifier = Modifier.clip(CircleShape).background(if (on) c.copy(alpha = 0.18f) else Tet.CardHi)
                    .toggleable(on, role = Role.Checkbox) { onTick(curve) }.padding(horizontal = 14.dp, vertical = 9.dp))
        }
    }
    val names = FLEET_MEASURES.toMap()
    QuietCard(Modifier.fillMaxWidth().tour("graphs")) { Strips(Fleet.strips(summary, FLEET_MEASURES.map { it.first }.filter { it in ticked }, window), colours, window, { m -> FLEET_MEASURES.indexOfFirst { it.first == m }.takeIf { it >= 0 } }) { names[it] ?: it } }
    if (summary.stepMismatch.isNotEmpty()) Text("Not added up, different time step: ${summary.stepMismatch.joinToString(", ")}", color = Tet.Muted, style = Type.small)
    // The server does not tell yet how many minutes a point covers, so the sum of tokens is worked out, and the page says so.
    Text("Tokens are estimated from one point every ${window.step / 60} minutes. Tokens that went on to another tetnic are counted on both.", color = Tet.Faint, style = Type.small)
    // 4. the machines: a tap opens the telemetry of one.
    Box(Modifier.tour("machines", summary.machines.joinToString { shortHost(it.host) + if (it.reached) "" else " (not reached)" })) { RowsCard(summary.machines) { m ->
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { m.members.firstOrNull()?.let(onOpenTetnic) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp))
        {
            Box(Modifier.size(12.dp).background(stripColor(colours[m.host]), CircleShape))
            Column(Modifier.weight(1f))
            {
                Text(shortHost(m.host), color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val since = m.staleAgeSeconds?.let { "${it / 60} min ago" }
                Text(if (!m.reached) (if (m.stale && since != null) "last answer $since" else "not reached") else listOfNotNull("${Fleet.tokens(m.tokensHandled)} tokens",
                        Fleet.diskGb(m.diskFree, m.diskFreeUnit)?.let { "${it.toInt()} GB free" }, if (m.members.size > 1) "${m.members.size} tetnics" else null).joinToString(" · "),
                        color = if (m.reached) Tet.Muted else Tet.Down, style = Type.small)
            }
            m.nowTemperatureC?.let { Pill("${it.toInt()}°C", kind = if (it >= Fleet.HOT_C) PillKind.Bad else if (it >= Fleet.WARM_C) PillKind.Warn else PillKind.Quiet) }
        }
    } }
}
