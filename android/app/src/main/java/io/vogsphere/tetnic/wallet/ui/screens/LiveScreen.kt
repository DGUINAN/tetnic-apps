package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.Section
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.components.Curve
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.Meter
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.Spark
import io.vogsphere.tetnic.wallet.ui.components.Tiles
import io.vogsphere.tetnic.wallet.ui.components.TimeCard
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.Waiting
import io.vogsphere.tetnic.wallet.ui.components.ago
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.shortNumber
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.Live
import io.vogsphere.tetnic.wallet.wallet.Machine
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry

/** The seconds that were told so far, put together; the last [keep] of them. */
class LiveTrack(private val keep: Int = 300) {
    private val rows = HashMap<String, ArrayDeque<Pair<Long, Double>>>()
    var until = 0L; private set

    fun add(l: Live) {
        fun put(name: String, v: List<Double>) { val q = rows.getOrPut(name) { ArrayDeque() }; v.forEachIndexed { i, x -> if (l.from + i > until) q.addLast(l.from + i to x) }; while (q.size > keep) q.removeFirst() }
        put("read", l.read); put("written", l.written); put("errors", l.errors); put("routes", l.routesOut)
        l.calls.forEach { (k, v) -> put("call:$k", v) }
        until = maxOf(until, l.until)
    }

    /** Sums of [step] seconds each as a rate per second: single seconds jump too much to be read. */
    fun perSecond(name: String, step: Int = 5): List<Pair<Long, Double?>> =
        rows[name].orEmpty().groupBy { it.first / step }.toSortedMap().filter { it.value.size == step }.map { (s, v) -> s * step * 1000 to v.sumOf { it.second } / step }
    fun total(name: String, seconds: Int = 60): Double = rows[name].orEmpty().filter { it.first > until - seconds }.sumOf { it.second }
    fun kinds(): List<String> = rows.keys.filter { it.startsWith("call:") }
}

private val CALLS = mapOf("chat" to "Chat", "route_in" to "Routes from others", "memory" to "Memories", "method" to "Methods", "exchange" to "Exchange", "chain" to "Blockchain", "user" to "Portal and app", "admin" to "Administration", "other" to "Other")

/** What the tetnic does right now, moving: tokens, calls, connections, routes, playground and machines. */
@Composable
fun LiveScreen(entry: TetnicEntry, mine: List<TetnicEntry>, admins: Set<String>, onBack: (() -> Unit)?) {
    val ask = remember(entry) { AdminClient(entry.url, entry.token) }
    val track = remember(entry.id) { LiveTrack() }
    val got = load(entry.id, entry.token, everyMs = 2_000) { ask.live(track.until).also { synchronized(track) { track.add(it) } } }
    val now = got.value

    Page("Live", entry.tokenLabel, onBack, right = { if (now != null && got.error == null) Pill("live", Modifier.tour("stream", says = "the live stream answers"), kind = PillKind.Ok) else if (now != null) Pill("no answer", Modifier.tour("stream", says = "the live stream does not answer"), kind = PillKind.Bad) }) {
        if (now == null) Waiting(got, "what is going on")
        else synchronized(track) {
            // What matters first: is it writing, and how fast.
            val writes = track.perSecond("written").lastOrNull()?.second ?: 0.0
            val failed = track.total("errors")
            GlowCard(Modifier.fillMaxWidth().tour("now", says = (if (now.running.isEmpty()) "Quiet at this moment" else now.running.size.toString() + " answers being written") + ", " + io.vogsphere.tetnic.wallet.ui.components.rate(writes) + " tokens a second")) { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (now.running.isEmpty()) "Quiet at this moment" else if (now.running.size == 1) "One answer is being written" else "${now.running.size} answers are being written", color = Tet.Muted, style = Type.small)
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(io.vogsphere.tetnic.wallet.ui.components.rate(writes), color = Tet.Ink, style = Type.hero, maxLines = 1)
                    Text("tokens a second", color = Tet.Muted, style = Type.small, modifier = Modifier.padding(bottom = 8.dp))
                }
                if (failed > 0) Text("${shortNumber(failed)} calls failed in the last minute. The log says why.", color = Tet.Down, style = Type.small)
                Spacer(Modifier.height(8.dp))
                Figures(listOf("${now.connections}" to "connections", shortNumber(track.kinds().sumOf { track.total(it) }) to "calls in a minute", shortNumber(track.total("routes")) to "routed in a minute") +
                    if (failed > 0) emptyList() else listOf("0" to "failed"))
            } }
            Graphs(listOf(Graph("Tokens written per second", listOf(Curve("written", track.perSecond("written"), Tet.chart[1]))), Graph("Tokens read per second", listOf(Curve("read", track.perSecond("read"))))))
            Section("Being answered", Modifier.tour("running", says = if (now.running.isEmpty()) "nobody is waiting" else now.running.joinToString("; ") { it.who.ifBlank { "somebody" } }.take(160)))
            if (now.running.isEmpty()) Text("Nobody is waiting for an answer at this moment.", color = Tet.Muted, style = Type.small)
            else RowsCard(now.running) { t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(when (t.where) { "route" -> TetIcons.Route; "from" -> TetIcons.Route; "proxy" -> TetIcons.Cloud; else -> TetIcons.Chip }, if (t.where == "from") Tet.Teal else Tet.Green)
                    Column(Modifier.weight(1f)) {
                        Text(t.who.ifBlank { "Somebody" }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(t.model, when (t.where) { "route" -> "on another tetnic"; "from" -> "asked by another tetnic"; "proxy" -> "at an outside service"; else -> "" }).filter { it.isNotBlank() }.joinToString(", "), color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (t.written == 0L) "reading" else "${shortNumber(t.written.toDouble())} tokens", color = Tet.Ink, style = Type.small)
                        Text(t.perSecond?.let { "${shortNumber(it)} a second" } ?: "${t.seconds.toInt()} s", color = Tet.Muted, style = Type.small)
                    }
                }
            }
            val kinds = track.kinds().map { it to track.total(it, 300) }.filter { it.second > 0 }.sortedByDescending { it.second }
            if (kinds.isNotEmpty()) {
                Section("Calls, last 5 minutes", Modifier.tour("calls", says = kinds.joinToString("; ") { (k, n) -> (CALLS[k.removePrefix("call:")] ?: k) + " " + n }.take(160)))
                RowsCard(kinds) { (k, n) -> Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(CALLS[k.removePrefix("call:")] ?: k.removePrefix("call:"), color = Tet.Ink, style = Type.h, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spark(track.perSecond(k, 15).map { it.second ?: 0.0 }.ifEmpty { listOf(0.0, 0.0) }, Tet.chart[0])
                    Text(shortNumber(n), color = Tet.Ink, style = Type.h, textAlign = TextAlign.End, modifier = Modifier.width(52.dp))
                } }
            }
            Section("Playground", Modifier.tour("playground", says = if (now.playground.isEmpty()) "no session lives here" else now.playground.joinToString("; ") { it.name }.take(160)))
            if (now.playground.isEmpty()) Text("No session lives in the playground.", color = Tet.Muted, style = Type.small)
            else RowsCard(now.playground.sortedByDescending { it.lastActive }) { s -> Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconChip(if (s.atWork) TetIcons.Play else TetIcons.Chat, if (s.atWork) Tet.Green else Tet.Faint)
                Column(Modifier.weight(1f)) { Text(s.name, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${s.model}, ${ago(s.lastActive)}", color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Pill(if (s.atWork) "at work" else s.state, kind = if (s.atWork) PillKind.Ok else PillKind.Quiet)
            } }
        }
        LiveMachine(entry)
        LiveMore(entry)
        Machines(mine.filter { it.token.isNotBlank() && it.id in admins })
    }
}

/** The machines of all tetnics where this phone is an administrator. Each is asked itself, with the key for it: none tells about another. */
@Composable
private fun Machines(all: List<TetnicEntry>) {
    if (all.isEmpty()) return
    Section("Machines", Modifier.tour("machines", says = "${all.size} machines"))
    val seen = remember { mutableStateMapOf<String, List<Double>>() }
    Tiles(all.map { t -> { mod: Modifier -> MachineTile(t, seen, mod) } }, least = 190, most = 3)
}

@Composable
private fun MachineTile(t: TetnicEntry, seen: MutableMap<String, List<Double>>, modifier: Modifier) {
    val got = load(t.id, t.token, everyMs = 4_000) { AdminClient(t.url, t.token, 8_000).machine() }
    var busy by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(got) { got.value?.takeIf { got.error == null }?.let { m ->
        busy = m.cards.mapNotNull { it.busy }.maxOrNull() ?: m.load?.let { l -> if (m.processors > 0) (100 * l / m.processors).coerceAtMost(100.0) else null }
        busy?.let { seen[t.id] = (seen[t.id].orEmpty() + it).takeLast(60) }
    } }
    QuietCard(modifier.fillMaxWidth()) {
        Text(t.tokenLabel, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val m: Machine? = got.value
        if (m == null || got.error != null) Text(got.error ?: "Asking…", color = if (got.error != null) Tet.Down else Tet.Muted, style = Type.small)
        if (m != null) Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val c = m.cards.firstOrNull()
            Text(if (c == null) "${m.processors} processors" else c.name + if (m.cards.size > 1) " and ${m.cards.size - 1} more" else "", color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(busy?.let { "${it.toInt()} %" } ?: "–", color = Tet.Ink, style = Type.big, modifier = Modifier.weight(1f))
                seen[t.id]?.takeIf { it.size > 1 }?.let { Spark(it, Tet.chart[0]) }
            }
            if (c?.usedMb != null && (c.totalMb ?: 0.0) > 0) { Meter((c.usedMb / c.totalMb!!).toFloat(), Modifier.fillMaxWidth()); Text("${shortNumber(c.usedMb / 1024)} of ${shortNumber(c.totalMb / 1024)} GB", color = Tet.Muted, style = Type.small) }
            else if (m.memoryGb > 0) { Meter(((m.memoryGb - m.freeMemoryGb) / m.memoryGb).toFloat(), Modifier.fillMaxWidth()); Text("${shortNumber(m.memoryGb - m.freeMemoryGb)} of ${shortNumber(m.memoryGb)} GB", color = Tet.Muted, style = Type.small) }
            val hot = listOfNotNull(c?.celsius?.let { "${it.toInt()} °C" }, c?.watts?.let { "${it.toInt()} W" })
            if (hot.isNotEmpty()) Text(hot.joinToString(", "), color = Tet.Muted, style = Type.small)
        }
    }
}
