package io.vogsphere.tetnic.wallet.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.data.AppState
import io.vogsphere.tetnic.wallet.ui.Dest
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.Section
import io.vogsphere.tetnic.wallet.ui.components.Segments
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.Waiting
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.Decision
import io.vogsphere.tetnic.wallet.wallet.Decisions
import io.vogsphere.tetnic.wallet.wallet.Need
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry

/*
 * The decisions of the group (concept: "Last decisions of the group", "Decisions") and what waits on the person ("Needs you").
 * Everything here is read; nothing is decided on this page. The tetnic lists what the chain records with a block: the shared
 * memories, what a developer key may do, the towels that are installed.
 */

private fun icon(d: Decision) = when (d.kind) { "memory" -> TetIcons.Memory; "devkey" -> TetIcons.Key; "towel" -> TetIcons.Register; else -> TetIcons.Chain }

private fun line(d: Decision, now: Long): String =
    listOfNotNull("block ${d.block}".takeIf { d.block >= 0 }, d.whenMs?.let { ago(it.toString(), now) }?.ifBlank { null }, d.by.takeIf { it.isNotBlank() }?.let { "by ${it.take(24)}" }).joinToString(" · ")

@Composable
private fun DecisionRow(d: Decision, now: Long, lit: Boolean = false, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconChip(icon(d), if (lit) Tet.Lime else if (d.open) Tet.Warn else Tet.Green)
        Column(Modifier.weight(1f)) {
            Text(d.title, color = if (d.open) Tet.Muted else Tet.Ink, style = Type.h, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(line(d, now), color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (d.open) Pill("open", kind = PillKind.Warn)
    }

@Composable
fun DecisionsScreen(entry: TetnicEntry, wide: Boolean, onBack: (() -> Unit)?, onMemory: (String) -> Unit, onBlock: (Long) -> Unit) {
    val ask = remember(entry.id, entry.token) { AdminClient(entry.url, entry.token) }
    val got = load(entry.id, entry.token, everyMs = 30_000) { ask.decisions(100) }
    var which by rememberSaveable { mutableStateOf(0) }
    var picked by rememberSaveable(entry.id) { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()
    val all = got.value
    val shown = Decisions.chosen(all.orEmpty(), which)
    val one = shown.firstOrNull { it.key == picked } ?: if (wide) shown.firstOrNull() else null

    val list: @Composable (Modifier) -> Unit = { room -> Box(room) { Page("Decisions", entry.tokenLabel, onBack) {
        Text("What the group decided, newest first: shared memories, what developer keys may do, installed towels.", color = Tet.Muted, style = Type.small)
        if (all == null) Waiting(got, "the decisions")
        else {
            if (all.any { it.open }) Segments(listOf("All", "Open", "Decided"), which, Modifier.tour("filter", says = listOf("All", "Open", "Decided")[which])) { which = it }
            if (shown.isEmpty()) Text(if (all.isEmpty()) "The group has decided nothing yet that is listed here." else "None.", color = Tet.Muted, style = Type.small)
            else RowsCard(shown, Modifier.tour("list", says = shown.joinToString("; ") { it.title }.take(160))) { d -> DecisionRow(d, now, lit = wide && d.key == one?.key) { picked = d.key } }
            if (all.any { it.open }) Text("An open one shows that it was proposed, not what it says. The text appears when it is decided.", color = Tet.Muted, style = Type.small)
        }
    } } }

    if (wide) Row(Modifier.fillMaxSize()) {
        list(Modifier.weight(1f).fillMaxHeight())
        Box(Modifier.padding(horizontal = 18.dp).width(1.dp).fillMaxHeight().background(Tet.Line))
        Box(Modifier.weight(1.25f).fillMaxHeight(), contentAlignment = if (one == null) Alignment.Center else Alignment.TopStart) {
            if (one == null) Text("Choose a decision to see it here.", color = Tet.Muted, style = Type.small)
            else OneDecision(one, now, null, onMemory, onBlock)
        }
    } else if (one != null) {
        BackHandler { picked = null }
        OneDecision(one, now, { picked = null }, onMemory, onBlock)
    } else list(Modifier.fillMaxSize())
}

@Composable
private fun OneDecision(d: Decision, now: Long, onBack: (() -> Unit)?, onMemory: (String) -> Unit, onBlock: (Long) -> Unit) =
    Page(if (d.open) "Open" else "Decided", Decisions.kindWord(d), onBack) {
        QuietCard(Modifier.fillMaxWidth().tour("state", says = (if (d.open) "not decided yet" else "decided") + " — " + d.title)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill(if (d.open) "not decided yet" else "decided", icon = if (d.open) TetIcons.Info else TetIcons.Check, kind = if (d.open) PillKind.Warn else PillKind.Ok)
                Text(d.title, color = Tet.Ink, style = Type.page)
                if (d.open) Text("It was proposed to the group. What it says appears when the group has decided.", color = Tet.Muted, style = Type.small)
                Row(Modifier.tour("links", says = listOfNotNull(if (d.id.isNotBlank() && !d.open) "Read the memory" else null, if (d.block >= 0) "Show the block" else null).joinToString(", ").ifBlank { "nothing to open" }), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (d.id.isNotBlank() && !d.open) SoftButton("Read the memory", small = true, icon = TetIcons.Memory) { onMemory(d.id) }
                    if (d.block >= 0) SoftButton("Show the block", small = true, icon = TetIcons.Chain) { onBlock(d.block) }
                }
            }
        }
        RowsCard(listOfNotNull("Kind" to Decisions.kindWord(d), ("Block" to d.block.toString()).takeIf { d.block >= 0 },
            d.whenMs?.let { "When" to (java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(it)) + ago(it.toString(), now).let { a -> if (a.isBlank()) "" else " ($a)" }) },
            ("By" to d.by).takeIf { d.by.isNotBlank() }), Modifier.tour("facts", says = "kind, block, when and who signed")) { (name, value) ->
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Text(name, color = Tet.Muted, style = Type.small)
                Text(value, color = Tet.Ink, style = Type.body)
            }
        }
        if (d.whenMs == null) Text("The chain gives the block of this decision, not a time of day.", color = Tet.Muted, style = Type.small)
    }

/** Home, compact: what waits on this person, and the last decisions of the group of the chosen tetnic. */
@Composable
fun HomeNeeds(ui: AppState.Ui, mine: List<TetnicEntry>, chosen: TetnicEntry?, onChoose: (String) -> Unit, onGo: (Dest) -> Unit) {
    val sel = chosen?.takeIf { it.token.isNotBlank() } ?: return
    val ask = remember(sel.id, sel.token) { AdminClient(sel.url, sel.token, 10_000) }
    val decisions = load(sel.id, sel.token, everyMs = 60_000) { ask.decisions(20) }.value.orEmpty()
    val messages = load(sel.id, sel.token, "messages", everyMs = 60_000) { ask.messages() }.value.orEmpty()
    val needs = Decisions.needs(mine.map { Triple(it.id, it.tokenLabel.ifBlank { "A key" }, ui.onKey[it.id]) }, messages, decisions)
    val now = System.currentTimeMillis()

    if (needs.isNotEmpty()) {
        Section("Needs you", Modifier.tour("needs", says = needs.filter { it.tetnic == chosen?.id }.joinToString("; ") { it.title }), right = { Pill(needs.size.toString(), kind = PillKind.Warn) })
        RowsCard(needs) { n ->
            Row(Modifier.fillMaxWidth().clickable {
                n.tetnic?.let(onChoose)
                onGo(when (n.kind) { Need.Kind.KeyEmpty, Need.Kind.KeyLow -> Dest.Usage; Need.Kind.Messages -> Dest.Messages; Need.Kind.Proposals -> Dest.Decisions; Need.Kind.SweepFailed -> Dest.Wallet })
            }.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconChip(when (n.kind) { Need.Kind.KeyEmpty, Need.Kind.KeyLow -> TetIcons.Key; Need.Kind.Messages -> TetIcons.Mail; Need.Kind.Proposals -> TetIcons.Info; Need.Kind.SweepFailed -> TetIcons.Wallet },
                    if (n.kind == Need.Kind.KeyEmpty || n.kind == Need.Kind.SweepFailed) Tet.Down else Tet.Warn)
                Column(Modifier.weight(1f)) {
                    Text(n.title, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(n.below, color = Tet.Muted, style = Type.small)
                }
                Icon(TetIcons.Right, null, tint = Tet.Muted, modifier = Modifier.size(20.dp))
            }
        }
    }
    val last = decisions.filter { !it.open }.take(3)
    if (last.isNotEmpty()) {
        Section("Last decisions of the group", right = { SoftButton("All", small = true) { onGo(Dest.Decisions) } })
        RowsCard(last) { d -> DecisionRow(d, now) { onGo(Dest.Decisions) } }
    }
}
