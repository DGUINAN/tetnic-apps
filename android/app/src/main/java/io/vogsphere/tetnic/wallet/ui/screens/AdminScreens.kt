package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.foundation.layout.widthIn
import io.vogsphere.tetnic.wallet.ui.components.coinName
import io.vogsphere.tetnic.wallet.ui.components.Fmt
import io.vogsphere.tetnic.wallet.ui.components.TokenCard
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.Section
import io.vogsphere.tetnic.wallet.ui.components.tour
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.components.Curve
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.Meter
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.PageHead
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.Segments
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.Tiles
import io.vogsphere.tetnic.wallet.ui.components.TimeCard
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.Waiting
import io.vogsphere.tetnic.wallet.ui.components.ago
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.plainError
import io.vogsphere.tetnic.wallet.ui.components.shortNumber
import io.vogsphere.tetnic.wallet.ui.components.watchLive
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.GpuCard
import io.vogsphere.tetnic.wallet.wallet.KeyRow
import io.vogsphere.tetnic.wallet.wallet.Machine
import io.vogsphere.tetnic.wallet.wallet.GroupRecorded
import io.vogsphere.tetnic.wallet.wallet.Recorded
import io.vogsphere.tetnic.wallet.wallet.RecordedGraph
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The pages behind the Admin tab. The tab is there when the chosen tetnic says that the key has the admin role; the tetnic checks
 * the role again for every answer, so hiding is for the eye and not for safety.
 */

private fun mark(status: String) = when (status.lowercase()) { "ok" -> "ok" to PillKind.Ok; "warning" -> "look" to PillKind.Warn; "critical" -> "problem" to PillKind.Bad; else -> status.ifBlank { "?" } to PillKind.Quiet }

/** The machine, its graphics cards, the model runner and the group: what is now, and how it went. */
@Composable
fun TelemetryScreen(entry: TetnicEntry, onBack: (() -> Unit)?) {
    val ask = remember(entry) { AdminClient(entry.url, entry.token) }
    var range by rememberSaveable { mutableStateOf(0) }
    val names = listOf("1 h", "24 h", "7 d", "30 d"); val asked = listOf("1h", "24h", "7d", "30d")
    val health = load(entry.id, entry.token, everyMs = 30_000) { ask.health() }
    val group = load(entry.id, entry.token, everyMs = 15_000) { ask.consensus() }
    val engine = load(entry.id, entry.token, range, everyMs = 30_000) { ask.engine(asked[range]) to System.currentTimeMillis() }
    // What the tetnic wrote down by itself, once a minute, also while nobody looked.
    var whole by rememberSaveable(entry.id) { mutableStateOf(false) }
    val recorded = load(entry.id, entry.token, "recorded", range, whole, everyMs = 60_000) {
        if (whole) ask.groupRecorded(Recorded.windows[range]) ?: GroupRecorded(emptyList(), 0, 0, emptyList()) else GroupRecorded(ask.recorded(Recorded.windows[range]), 1, 1, emptyList())
    }
    // The cards are asked every few seconds while the page is open; the curve is made of these answers.
    val seen = remember(entry.id) { mutableStateListOf<Pair<Long, Machine>>() }
    val machine = load(entry.id, entry.token, everyMs = 4_000) { ask.machine() }
    LaunchedEffect(machine) { machine.value?.let { if (machine.error == null) { seen += System.currentTimeMillis() to it; if (seen.size > 450) seen.removeAt(0) } } }

    val watched = watchLive(entry.id, entry.token, ask)
    io.vogsphere.tetnic.wallet.ui.components.TourHost("app/admin/telemetry", entry.url, entry.token) {
    Page("Telemetry", entry.tokenLabel, onBack, right = { health.value?.let { val (t, k) = mark(it.status); Pill(t, kind = k) } }) {
        Waiting(health, "how the tetnic is")
        // First the answer to "is it well", and when it is not, the reason in the tetnic's own words.
        health.value?.let { h ->
            val wrong = h.lines.filter { it.status.lowercase() != "ok" }
            GlowCard(Modifier.fillMaxWidth().tour("health", says = "status ${h.status}" + wrong.joinToString("") { "; ${it.what}: ${it.says}" })) { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(when (h.status.lowercase()) { "ok" -> "All is well"; "warning" -> "Something to look at"; "critical" -> "There is a problem"; else -> "The tetnic did not say how it is" }, color = Tet.Ink, style = Type.big)
                if (wrong.isEmpty()) Text(if (h.status.lowercase() == "ok") "${h.lines.size} checks, all fine." else "It names no check that failed.", color = Tet.Muted, style = Type.small)
                wrong.forEach { l ->
                    Text("${l.what}: ${l.says}", color = if (l.status.lowercase() == "critical") Tet.Down else Tet.Warn, style = Type.small)
                    if (l.advice.isNotBlank()) Text(l.advice, color = Tet.Muted, style = Type.small)
                }
            } }
        }
        machine.value?.let { m ->
            m.cards.forEachIndexed { i, c -> Column(if (i == 0) Modifier.tour("gpu", says = m.cards.joinToString("; ") { g -> listOfNotNull(g.name, g.celsius?.let { "${it.toInt()} °C" }, g.busy?.let { "${it.toInt()} % busy" },
                    g.usedMb?.let { u -> g.totalMb?.let { "memory ${(u / 1024).toInt()} of ${(it / 1024).toInt()} GB" } }, g.watts?.let { "${it.toInt()} W" }).joinToString(", ") }) else Modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) { GpuBlock(c, seen.mapNotNull { (t, x) -> x.cards.getOrNull(i)?.let { t to it } }) } }
            QuietCard(Modifier.fillMaxWidth().tour("machine", says = "load ${m.load?.let { shortNumber(it) } ?: "?"} on ${m.processors} processors; memory ${shortNumber(m.memoryGb - m.freeMemoryGb)} of ${shortNumber(m.memoryGb)} GB used; disk ${shortNumber(m.freeDiskGb)} of ${shortNumber(m.diskGb)} GB free")) {
                Text("Machine", color = Tet.Ink, style = Type.h)
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (m.load != null && m.processors > 0) Used("Processors", (m.load / m.processors).toFloat(), "load ${shortNumber(m.load)} on ${m.processors}")
                    if (m.memoryGb > 0) Used("Memory", ((m.memoryGb - m.freeMemoryGb) / m.memoryGb).toFloat(), "${shortNumber(m.memoryGb - m.freeMemoryGb)} of ${shortNumber(m.memoryGb)} GB")
                    if (m.heapLimitGb > 0) Used("This tetnic", (m.heapGb / m.heapLimitGb).toFloat(), "${shortNumber(m.heapGb)} of ${shortNumber(m.heapLimitGb)} GB")
                    if (m.diskGb > 0) Used("Disk", ((m.diskGb - m.freeDiskGb) / m.diskGb).toFloat(), "${shortNumber(m.freeDiskGb)} GB free")
                }
            }
        }

        LiveGraphs(watched)

        // One choice of time for every graph below it.
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).tour("range", says = "showing ${names[range]}"), verticalAlignment = Alignment.CenterVertically) {
            Text("Over time", color = Tet.Ink, style = Type.head, modifier = Modifier.weight(1f))
            Segments(names, range) { range = it }
        }
        Box(Modifier.fillMaxWidth().tour("scope", says = if (whole) "whole group" else "this member only")) { Segments(listOf("This member", "Whole group"), if (whole) 1 else 0) { whole = it == 1 } }
        Waiting(recorded, if (whole) "what the group recorded" else "what was recorded")
        recorded.value?.let { answer ->
            val all = answer.graphs
            if (whole && answer.asked == 0) Text("This tetnic can't ask the others of its group yet.", color = Tet.Muted, style = Type.small)
            else if (whole) Text("${answer.answered} of ${answer.asked} members are in these graphs." + answer.missing.joinToString("") { (who, why) -> "\n$who: $why" }, color = Tet.Muted, style = Type.small)
            if (all.isEmpty() && answer.asked > 0) Text(if (whole) "The group recorded nothing in this time." else "This tetnic recorded nothing in this time.", color = Tet.Muted, style = Type.small)
            RecordedGraph.Part.entries.forEach { part ->
                val mine = all.filter { it.part == part }
                if (mine.isNotEmpty()) {
                    Section(part.title)
                    Graphs(mine.map { g -> Graph(g.title, g.curves.mapIndexed { i, c -> Curve(c.name, c.points, Tet.chart[i % Tet.chart.size]) }, g.unit, g.top) })
                }
            }
        }
        Box(Modifier.fillMaxWidth().tour("models", says = engine.value?.first?.let { e -> "${e.requests} requests, ${e.errors} failed, first word after ${e.firstWordMs?.let { seconds(it) } ?: "?"} on average, over ${names[range]}" })) { Section("Models, all requests") }
        if (engine.value != null && engine.value.first == null) Text("This tetnic keeps no statistics of its models.", color = Tet.Muted, style = Type.small)
        else if (engine.value == null) Waiting(engine, "the statistics")
        engine.value?.let { (e, now) -> if (e != null) {
            QuietCard(Modifier.fillMaxWidth()) { Figures(listOf(
                shortNumber(e.requests.toDouble()) to "requests", shortNumber(e.errors.toDouble()) to "failed", shortNumber(e.read.toDouble()) to "tokens read",
                shortNumber(e.written.toDouble()) to "written", (e.firstWordMs?.let { seconds(it) } ?: "–") to "to the first word", (e.readPerSecond?.let { io.vogsphere.tetnic.wallet.ui.components.rate(it) } ?: "–") to "read a second", (e.perSecond?.let { io.vogsphere.tetnic.wallet.ui.components.rate(it) } ?: "–") to "written a second")) }
            if (e.models.size > 1) io.vogsphere.tetnic.wallet.ui.components.SpeedCard(e.models.map { it.speed })
            val start = now - listOf(3_600_000L, 86_400_000L, 7 * 86_400_000L, 30 * 86_400_000L)[range]
            // A slot without a request was empty, not unknown: amounts fall to 0 there, times have nothing to say.
            val slots = slots(start, now, e.slotMs)
            val by = e.points.associateBy { it.at / e.slotMs }
            fun of(read: (io.vogsphere.tetnic.wallet.wallet.EnginePoint) -> Double?, empty: Double? = null) = slots.map { it to (by[it / e.slotMs]?.let(read) ?: empty) }
            Graphs(listOf(
                Graph("Requests", listOf(Curve("requests", of({ it.requests }, 0.0)))),
                Graph("Tokens", listOf(Curve("read", of({ it.read }, 0.0)), Curve("written", of({ it.written }, 0.0), Tet.chart[1]))),
                Graph("Written per second", listOf(Curve("written", of({ it.perSecond }), Tet.chart[1])), show = { io.vogsphere.tetnic.wallet.ui.components.rate(it) }),
                Graph("Read per second", listOf(Curve("read", of({ it.readPerSecond }))), show = { io.vogsphere.tetnic.wallet.ui.components.rate(it) }),
                Graph("Time to the first word", listOf(Curve("wait", of({ it.firstWordMs?.div(1000) }))), unit = " s"),
            ))
        } }

        health.value?.let { h ->
            Box(Modifier.fillMaxWidth().tour("history")) { Section("Tetnic, last ${span(h.history)}") }
            Graphs(listOf(
                Graph("Memory in use", listOf(Curve("heap", h.history.map { it.at to it.heap })), unit = " %"),
                Graph("Threads", listOf(Curve("threads", h.history.map { it.at to it.threads }))),
                Graph("Model runner answers in", listOf(Curve("answer", h.history.map { it.at to it.engineMs })), unit = " ms"),
                Graph("Disk free", listOf(Curve("free", h.history.map { it.at to it.diskFree })), unit = " %", top = 100.0),
            ))
            Box(Modifier.fillMaxWidth().tour("state", says = h.lines.joinToString("; ") { "${it.what}: ${it.status}, ${it.says}" })) { Section("State") }
            RowsCard(h.lines) { l ->
                val (t, k) = mark(l.status)
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.what, color = Tet.Ink, style = Type.h)
                        Text(l.says, color = Tet.Muted, style = Type.small)
                        if (l.status != "ok" && l.advice.isNotBlank()) Text(l.advice, color = Tet.Faint, style = Type.small)
                    }
                    Pill(t, kind = k)
                }
            }
        }
        group.value?.let { g ->
            Box(Modifier.fillMaxWidth().tour("group", says = "${g.commissioned} members, ${g.required} needed to agree, epoch ${g.epoch}")) { Section("Group") }
            QuietCard(Modifier.fillMaxWidth()) { Figures(listOf("${g.commissioned}" to "members", "${g.required}" to "needed to agree", shortNumber(g.epoch.toDouble()) to "epoch", AdminClient.span(g.uptimeSeconds) to "running")) }
            RowsCard(g.members) { m ->
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(m.id, color = Tet.Ink, style = Type.mono, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (m.self) Pill("this one", kind = PillKind.Ok)
                }
            }
        }
    }
    }
}

/** The beginnings of all slots of [step] ms from [from] to [to]. */
internal fun slots(from: Long, to: Long, step: Long): List<Long> = if (step <= 0) emptyList() else (from / step..to / step).map { it * step }

private fun span(h: List<io.vogsphere.tetnic.wallet.wallet.HealthPoint>) = if (h.size < 2) "hours" else AdminClient.span((h.last().at - h.first().at) / 1000)
private fun seconds(ms: Double) = if (ms < 1000) "${ms.toInt()} ms" else "${shortNumber(ms / 1000)} s"

private val whole: (Double) -> String = { Math.round(it).toString() }

/** One graphics card: now in figures, and the course since the page was opened. */
@Composable
private fun GpuBlock(c: GpuCard, past: List<Pair<Long, GpuCard>>) {
    QuietCard(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconChip(TetIcons.Chip)
            Column(Modifier.weight(1f)) { Text(c.name, color = Tet.Ink, style = Type.h, maxLines = 2); Text("Graphics card", color = Tet.Muted, style = Type.small) }
            c.celsius?.let { Text("${it.toInt()} °C", color = if (it >= 85) Tet.Down else Tet.Ink, style = Type.big) }
        }
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            c.busy?.let { Used("Busy", (it / 100).toFloat(), "${it.toInt()} %") }
            if (c.usedMb != null && (c.totalMb ?: 0.0) > 0) Used("Memory", (c.usedMb / c.totalMb!!).toFloat(), "${shortNumber(c.usedMb / 1024)} of ${shortNumber(c.totalMb / 1024)} GB")
            c.watts?.let { w -> if ((c.limitWatts ?: 0.0) > 0) Used("Power", (w / c.limitWatts!!).toFloat(), "${w.toInt()} of ${c.limitWatts.toInt()} W") else Used("Power", 0f, "${w.toInt()} W") }
        }
    }
    if (past.size > 1) Tiles(listOfNotNull<@Composable (Modifier) -> Unit>(
        if (c.busy != null) { mod -> TimeCard("Busy", listOf(Curve("busy", past.map { it.first to it.second.busy })), mod, unit = " %", top = 100.0, show = whole) } else null,
        if (c.watts != null) { mod -> TimeCard("Power", listOf(Curve("power", past.map { it.first to it.second.watts })), mod, unit = " W", show = whole) } else null,
        if (c.celsius != null) { mod -> TimeCard("Temperature", listOf(Curve("chip", past.map { it.first to it.second.celsius })) +
            (if (c.memoryCelsius != null) listOf(Curve("memory", past.map { it.first to it.second.memoryCelsius }, Tet.chart[1])) else emptyList()), mod, unit = " °C", show = whole) } else null,
    ), least = 190)
}

@Composable
private fun Used(what: String, part: Float, says: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(what, color = Tet.Muted, style = Type.small, modifier = Modifier.width(78.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    Meter(part, Modifier.weight(1f), if (part >= 0.95f) Tet.Warn else Tet.chart[0])
    Text(says, color = Tet.Ink, style = Type.small, textAlign = TextAlign.End, modifier = Modifier.weight(1.3f), maxLines = 2)
}

/** What happens this second, from the live stream. Nothing at all on a tetnic without one. */
@Composable
private fun LiveGraphs(w: io.vogsphere.tetnic.wallet.ui.components.Watched) {
    val last = w.feed.last ?: return
    val cards = w.feed.names.mapNotNull { Regex("^gpu/(\\d+)/").find(it)?.groupValues?.get(1)?.toInt() }.distinct().sorted()
    fun ofCards(what: String) = cards.mapIndexed { i, n -> Curve(if (cards.size > 1) "card ${n + 1}" else what, w.feed.points("gpu/$n/$what"), Tet.chart[i % Tet.chart.size]) }
    val all = listOf(
        Graph("Tokens a second", listOf(Curve("read", w.feed.points("live/tokens_in")), Curve("written", w.feed.points("live/tokens_out"), Tet.chart[1]))),
        Graph("At work", listOf(Curve("calls", w.feed.points("live/running"), Tet.chart[1]))),
        Graph("Graphics card, busy", ofCards("utilization"), " %", 100.0),
        Graph("Graphics card, power", ofCards("power"), " W"),
        Graph("Processors, load", listOf(Curve("load", w.feed.points("cpu/load_average_1m")))),
    ).filter { g -> g.curves.any { c -> c.points.any { it.second != null } } }
    if (all.isEmpty()) return
    Text("Right now", color = Tet.Ink, style = Type.head, modifier = Modifier.padding(top = 6.dp))
    if (!w.open) Text("The live stream is interrupted. The app tries again every few seconds.", color = Tet.Muted, style = Type.small)
    Tiles(all.map { g -> { mod: Modifier -> io.vogsphere.tetnic.wallet.ui.components.LiveCard(g.title, g.curves, last, w.open, mod, g.unit, g.top, g.show) } }, least = 190, most = 2)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Figures(all: List<Pair<String, String>>) = FlowRow(horizontalArrangement = Arrangement.spacedBy(26.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    all.forEach { (n, what) -> Column { Text(n, color = Tet.Ink, style = Type.big); Text(what, color = Tet.Muted, style = Type.small) } }
}

/** One graph of a page: its name, its curves, and how its values are written. */
internal class Graph(val title: String, val curves: List<Curve>, val unit: String = "", val top: Double? = null, val show: (Double) -> String = { shortNumber(it) })

/** Graphs in pairs where there is room. One that lies flat at zero, or has no figures, is one quiet sentence instead of an empty picture. */
@Composable
internal fun Graphs(all: List<Graph>) {
    val (flat, drawn) = all.partition { g -> g.curves.all { c -> c.points.all { (it.second ?: 0.0) == 0.0 } } }
    if (drawn.isNotEmpty()) Tiles(drawn.map { g -> { mod: Modifier -> TimeCard(g.title, g.curves, mod, g.unit, g.top, g.show) } }, least = 190, most = 2)
    if (flat.isNotEmpty()) Text("At zero, or without figures, in this time: " + flat.joinToString(", ") { it.title.replaceFirstChar { c -> c.lowercase() } } + ".", color = Tet.Muted, style = Type.small, modifier = Modifier.padding(horizontal = 4.dp))
}

// ---- everybody's access keys --------------------------------------------------------------------------------------------

/** All access keys of this tetnic: who used it how much, with which roles. Roles can be given and taken, a key can be ended. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AllKeysScreen(entry: TetnicEntry, onBack: (() -> Unit)?) {
    val ask = remember(entry) { AdminClient(entry.url, entry.token) }
    var turn by remember { mutableStateOf(0) }
    var order by rememberSaveable { mutableStateOf(0) }
    var words by rememberSaveable { mutableStateOf("") }
    var open by remember { mutableStateOf<KeyRow?>(null) }
    var ending by remember { mutableStateOf<KeyRow?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val keys = load(entry.id, entry.token, turn) { ask.allKeys().let { l -> val me = runCatching { ask.myKeys().firstOrNull { it.self }?.hash }.getOrNull(); l.map { if (me != null && it.hash.startsWith(me)) it.copy(self = true) else it } } }
    val roles = load(entry.id, entry.token) { ask.roles() }
    var kept by remember(entry.id) { mutableStateOf<List<KeyRow>>(emptyList()) }
    LaunchedEffect(keys.value) { keys.value?.let { l -> kept = l; open = open?.let { o -> l.firstOrNull { it.hash == o.hash } } } }

    fun change(what: () -> Unit) { scope.launch {
        said = try { withContext(Dispatchers.IO) { what() }; null } catch (e: CancellationException) { throw e } catch (e: Exception) { plainError(e) }
        turn++
    } }

    val one = open
    if (one != null) Page(one.label, if (one.owner.isNotBlank()) one.owner else "made ${ago(one.created)}", onBack = { open = null }, right = { if (one.revoked) Pill("ended", kind = PillKind.Bad) }) {
        said?.let { Text(it, color = Tet.Down, style = Type.small) }
        val most = one.money.filter { it.amount.signum() > 0 }.maxByOrNull { it.amount }
        TokenCard(group = entry.tokenLabel, chain = one.hash, pill = if (one.self) "this phone" else null,
            caption = if (most != null) "Left on this key" else "Access key",
            value = when { one.revoked -> "Ended"; most != null -> Fmt.amount(most.amount, 2); one.cover != null -> "Covered"; else -> "Empty" },
            below = when { one.revoked -> "nobody can use it"; most != null -> coinName(most.currency); else -> one.cover ?: "it needs value or a plan" },
            foot = one.roles.joinToString(", ").ifBlank { "no role" }, modifier = Modifier.widthIn(max = 420.dp).tour("card", says = one.label + " — " + when { one.revoked -> "ended" ; most != null -> Fmt.amount(most.amount, 2) + " left" ; else -> "empty" }))
        QuietCard(Modifier.fillMaxWidth().tour("figures", says = shortNumber(one.calls.toDouble()) + " calls, " + shortNumber(one.read.toDouble()) + " tokens read, " + shortNumber(one.written.toDouble()) + " written")) { Figures(listOf(shortNumber(one.calls.toDouble()) to "calls", shortNumber(one.read.toDouble()) to "tokens read", shortNumber(one.written.toDouble()) to "written")) }
        if (one.money.size > 1 || one.money.any { it.loaded != it.amount }) io.vogsphere.tetnic.wallet.ui.components.MoneyCard(one.money, one.cover)
        if (!one.revoked) {
            CoinsAndPlans(ask, one) { turn++ }
            Section("What this key may do", Modifier.tour("roles", says = one.roles.joinToString(", ").ifBlank { "no role" }))
            if (roles.value == null) Waiting(roles, "the roles")
            roles.value?.let { all -> RowsCard(all) { (name, about) ->
                val has = name in one.roles
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(name.replaceFirstChar { it.uppercase() }, color = Tet.Ink, style = Type.h); Text(about, color = Tet.Muted, style = Type.small) }
                    TetSwitch(has) { change { ask.setRole(one.hash, name, !has) } }
                }
            } }
            SoftButton("End this key", Modifier.tour("end"), small = true, color = Tet.Down) { ending = one }
        }
        Text("Fingerprint ${one.hash.take(16)}", color = Tet.Faint, style = Type.mono)
    } else Page("All access keys", entry.tokenLabel, onBack, right = { SoftButton("Again", icon = TetIcons.Again, small = true) { turn++ } }) {
        if (kept.isEmpty() || keys.error != null) Waiting(keys, "the keys")
        val live = kept.filter { !it.revoked }
        if (kept.isNotEmpty()) QuietCard(Modifier.fillMaxWidth()) { Figures(listOf("${live.size}" to "keys in use", shortNumber(kept.sumOf { it.calls }.toDouble()) to "calls", shortNumber(kept.sumOf { it.read }.toDouble()) to "tokens read", shortNumber(kept.sumOf { it.written }.toDouble()) to "written")) }
        TetField(words, "Find a key") { words = it }
        Segments(listOf("Most used", "Newest", "Ended"), order) { order = it }
        val shown = kept.filter { it.revoked == (order == 2) && (words.isBlank() || listOf(it.label, it.owner, it.roles.joinToString(" ")).any { t -> t.contains(words.trim(), ignoreCase = true) }) }
            .let { l -> if (order == 0) l.sortedByDescending { it.read + it.written } else l.sortedByDescending { it.created } }.sortedByDescending { it.self }   // one's own key stands first
        val most = shown.maxOfOrNull { it.read + it.written } ?: 0
        if (shown.isNotEmpty()) RowsCard(shown, Modifier.tour("list", says = "${shown.size} keys: " + shown.joinToString("; ") { it.label }.take(160))) { k ->
            Row(Modifier.fillMaxWidth().clickable { said = null; open = k }.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconChip(TetIcons.Key, if ("admin" in k.roles) Tet.Warn else Tet.Green)
                Column(Modifier.weight(1f)) {
                    Text(k.label, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull("this phone".takeIf { k.self }, k.roles.joinToString(", ").ifBlank { "no role" }, ago(k.created)).joinToString(" · "), color = if (k.self) Tet.Green else Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    io.vogsphere.tetnic.wallet.ui.components.MoneyLine(k.money)
                }
                Column(Modifier.width(84.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(shortNumber((k.read + k.written).toDouble()), color = Tet.Ink, style = Type.h)
                    if (most > 0) Meter((k.read + k.written).toFloat() / most, Modifier.fillMaxWidth())
                }
            }
        } else if (kept.isNotEmpty()) Text("No such key.", color = Tet.Muted, style = Type.small)
    }
    ending?.let { k -> AlertDialog(onDismissRequest = { ending = null }, containerColor = Tet.CardHi,
        title = { Text("End the key “${k.label}”?", color = Tet.Ink, style = Type.h) },
        text = { Text("Whoever uses it is locked out at once. This cannot be taken back; a new key can be made.", color = Tet.Muted, style = Type.small) },
        confirmButton = { SoftButton("End it", small = true, color = Tet.Down) { ending = null; change { ask.revokeKey(k.hash) } } },
        dismissButton = { SoftButton("Keep it", small = true) { ending = null } }) }
}

@Composable
internal fun TetSwitch(on: Boolean, change: (Boolean) -> Unit) = Switch(on, change, colors = SwitchDefaults.colors(
    checkedThumbColor = Tet.OnMain, checkedTrackColor = Tet.Green, uncheckedThumbColor = Tet.Muted, uncheckedTrackColor = Tet.CardHi, uncheckedBorderColor = Tet.Line))

// ---- log ----------------------------------------------------------------------------------------------------------------

@Composable
fun LogScreen(entry: TetnicEntry, onBack: (() -> Unit)?) {
    val ask = remember(entry) { AdminClient(entry.url, entry.token) }
    var level by rememberSaveable { mutableStateOf(0) }
    var words by rememberSaveable { mutableStateOf("") }
    var asked by remember { mutableStateOf("") }
    LaunchedEffect(words) { kotlinx.coroutines.delay(400); asked = words.trim() }
    val log = load(entry.id, entry.token, level, asked, everyMs = 5_000) { ask.log(listOf("", "info", "warn", "error")[level], asked) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageHead("Log", entry.tokenLabel, onBack)
        Segments(listOf("All", "Info", "Warnings", "Errors"), level, Modifier.tour("level", says = listOf("All", "Info", "Warnings", "Errors")[level] + " shown")) { level = it }
        TetField(words, "Find in the log", Modifier.tour("find", says = if (words.isBlank()) "nothing typed" else words)) { words = it }
        if (log.value == null || log.error != null) Waiting(log, "the log")
        if (log.value?.isEmpty() == true) Text("Nothing of this kind was written since the tetnic started.", color = Tet.Muted, style = Type.small)
        LazyColumn(Modifier.weight(1f).tour("lines", says = "${log.value?.size ?: 0} lines, newest first")) { items(log.value.orEmpty().asReversed()) { l ->
            Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                Text(listOf(l.at, l.level.lowercase(), l.logger).filter { it.isNotBlank() }.joinToString(" · "), style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = when { l.level.startsWith("ERR", true) || l.level.startsWith("SEV", true) -> Tet.Down; l.level.startsWith("WARN", true) -> Tet.Warn; else -> Tet.Faint })
                Text(l.message, color = Tet.Ink, style = Type.mono)
            }
            HorizontalDivider(thickness = 1.dp, color = Tet.Line)
        } }
    }
}

// ---- phones -------------------------------------------------------------------------------------------------------------

/** The phones that may answer for an administrator here. */
@Composable
fun PhonesScreen(entry: TetnicEntry, onBack: (() -> Unit)?) {
    val ask = remember(entry) { AdminClient(entry.url, entry.token) }
    var turn by remember { mutableStateOf(0) }
    var ending by remember { mutableStateOf<Pair<String, String>?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val phones = load(entry.id, entry.token, turn) { ask.phones() }
    Page("Phones", entry.tokenLabel, onBack) {
        Text("A phone in this list can sign in to the administration and make access keys.", color = Tet.Muted, style = Type.small)
        said?.let { Text(it, color = Tet.Down, style = Type.small) }
        if (phones.value == null) Waiting(phones, "the phones")
        val all = phones.value.orEmpty().sortedWith(compareBy({ it.revoked }, { -maxOf(it.lastUsed, it.created) }))
        if (all.isNotEmpty()) RowsCard(all, Modifier.tour("list", says = "${all.count { !it.revoked }} phones: " + all.joinToString("; ") { it.name.ifBlank { "Phone" } }.take(160))) { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconChip(TetIcons.Phone, if (p.revoked) Tet.Faint else Tet.Green)
                Column(Modifier.weight(1f)) {
                    Text(p.name.ifBlank { "Phone" }, color = if (p.revoked) Tet.Muted else Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("added ${ago(p.created)}, used ${ago(p.lastUsed)}", color = Tet.Muted, style = Type.small)
                    Text(p.id.take(8), color = Tet.Faint, style = Type.mono)
                }
                if (p.revoked) Pill("removed") else SoftButton("Remove", Modifier.tour("remove", says = "take away what this phone may do here"), small = true, color = Tet.Down) { ending = p.id to p.name }
            }
        }
    }
    ending?.let { (id, name) -> AlertDialog(onDismissRequest = { ending = null }, containerColor = Tet.CardHi,
        title = { Text("Remove “$name”?", color = Tet.Ink, style = Type.h) },
        text = { Text("It can no longer sign in or make keys here. Keys that it made stay until you end them.", color = Tet.Muted, style = Type.small) },
        confirmButton = { SoftButton("Remove", small = true, color = Tet.Down) { ending = null; scope.launch {
            said = try { withContext(Dispatchers.IO) { ask.revokePhone(id) }; null } catch (e: CancellationException) { throw e } catch (e: Exception) { plainError(e) }; turn++ } } },
        dismissButton = { SoftButton("Keep it", small = true) { ending = null } }) }
}
