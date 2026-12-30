package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.Waiting
import io.vogsphere.tetnic.wallet.ui.components.MerkleView
import io.vogsphere.tetnic.wallet.ui.components.Seal
import io.vogsphere.tetnic.wallet.ui.components.SealCard
import io.vogsphere.tetnic.wallet.ui.components.SealDots
import io.vogsphere.tetnic.wallet.ui.components.SealPill
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.plainError
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.Block
import io.vogsphere.tetnic.wallet.wallet.BlockHits
import io.vogsphere.tetnic.wallet.wallet.BlockRow
import io.vogsphere.tetnic.wallet.wallet.ChainClient
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The chain of the chosen group, for everyone. */
@Composable
fun ExplorerScreen(entry: TetnicEntry, onBack: (() -> Unit)?, start: Long? = null, onMemories: (() -> Unit)? = null, wide: Boolean = false) {
    val ask = remember(entry.url) { ChainClient(entry.url) }
    // The blocks that were opened one after the other; back goes to the one before.
    var way by rememberSaveable { mutableStateOf(listOfNotNull(start)) }
    BackHandler(enabled = way.isNotEmpty()) { way = way.dropLast(1) }
    val open: (Long) -> Unit = { way = way + it }
    if (wide) {
        // Unfolded: the flight and the list on the left, and beside them the block that was opened, or else the one the flight rests on.
        var front by remember { mutableStateOf<Long?>(null) }
        val shown = way.lastOrNull() ?: front
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) { Blocks(ask, entry, onBack, { way = listOf(it) }, onMemories, onFront = { front = it }) }
            Box(Modifier.padding(horizontal = 18.dp).width(1.dp).fillMaxHeight().background(Tet.Line))
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = if (shown == null) Alignment.Center else Alignment.TopStart) {
                if (shown == null) Text("Tap a block to see it here.", color = Tet.Muted, style = Type.small)
                else androidx.compose.runtime.key(shown) { BlockScreen(ask, shown, onBack = if (way.size > 1) ({ way = way.dropLast(1) }) else null, onOpen = { if (it != shown) way = (if (way.isEmpty()) listOf(shown) else way) + it }) }
            }
        }
        return
    }
    val one = way.lastOrNull()
    if (one != null) androidx.compose.runtime.key(one) { BlockScreen(ask, one, onBack = { way = way.dropLast(1) }, onOpen = open) }
    else Blocks(ask, entry, onBack, open, onMemories)
}

@Composable
private fun Blocks(ask: ChainClient, entry: TetnicEntry, onBack: (() -> Unit)?, onOpen: (Long) -> Unit, onMemories: (() -> Unit)? = null, onFront: ((Long) -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val newest = load(entry.url, everyMs = 5_000) { ask.blocks() }
    var older by remember { mutableStateOf<List<BlockRow>>(emptyList()) }
    var next by remember { mutableStateOf<Long?>(null) }
    var words by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<BlockHits?>(null) }
    var busy by remember { mutableStateOf(false) }
    var full by rememberSaveable { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(newest.value) { if (older.isEmpty()) next = newest.value?.next }

    fun run(what: () -> Unit) { if (busy) return; busy = true; said = null; scope.launch {
        said = try { withContext(Dispatchers.IO) { what() }; null } catch (e: CancellationException) { throw e } catch (e: Exception) { plainError(e) }
        busy = false
    } }
    fun search(on: Boolean) = run {
        val more = ask.find(words, if (on) found?.next else null)
        found = if (on) BlockHits(found?.hits.orEmpty() + more.hits, more.next) else more
    }

    val first = newest.value?.rows.orEmpty(); val end = older.firstOrNull()?.epoch
    val rows = (if (end == null) first else first.filter { it.epoch > end }) + older
    val more = { val from = next; if (from != null && rows.isNotEmpty()) run {
        // What is on screen is kept, so that new blocks on top do not tear a hole into the list.
        val page = ask.blocks(rows.last().epoch)
        older = (if (older.isEmpty()) rows else older) + page.rows; next = page.next
    } }
    if (full) androidx.compose.ui.window.Dialog({ full = false }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        ChainFlight(ask, rows, Modifier.fillMaxSize(), true, { full = false }, more) { full = false; onOpen(it) }
    }

    Page("Blockchain", entry.tokenLabel, onBack, right = { newest.value?.head?.let { Pill("block $it", Modifier.tour("head", says = "block $it"), kind = PillKind.Ok) } }) {

        // What the group wrote down is read beside what it decided: the memories, from the blockchain view.

        if (onMemories != null) SoftButton("Memories", Modifier.tour("memories", says = "the group's memories"), icon = TetIcons.Memory, small = true) { onMemories() }
        Row(Modifier.tour("find", says = words.ifBlank { "no number, hash or address typed" }), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TetField(words, "Block number, hash or address", Modifier.weight(1f)) { words = it; if (it.isBlank()) found = null }
            SoftButton(if (busy) "…" else "Find", icon = TetIcons.Search, small = true, enabled = words.trim().length >= 1 && !busy) { search(false) }
        }
        said?.let { Text(it, color = Tet.Down, style = Type.small) }
        val f = found
        if (f != null) {
            if (f.hits.isEmpty()) Text(if (f.next == null) "Nothing in this chain has that." else "Not found yet, down to block ${f.next}.", color = Tet.Muted, style = Type.small)
            else RowsCard(f.hits, Modifier.tour("hits", says = "${f.hits.size} blocks: " + f.hits.joinToString("; ") { "block " + it.first }.take(160))) { (epoch, where) -> Row(Modifier.fillMaxWidth().clickable { onOpen(epoch) }.padding(vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconChip(TetIcons.Chain)
                Column(Modifier.weight(1f)) {
                    Text("Block $epoch", color = Tet.Ink, style = Type.h)
                    Text(when (where) { "root" -> "its fingerprint"; "artifact" -> "the fingerprint of something in it"; "content" -> "stands in its content"; else -> "by number" }, color = Tet.Muted, style = Type.small)
                }
                Icon(TetIcons.Right, null, tint = Tet.Muted, modifier = Modifier.size(20.dp))
            } }
            if (f.next != null) SoftButton("Search older blocks", small = true, enabled = !busy) { search(true) }
            return@Page
        }
        if (newest.value == null || newest.error != null) Waiting(newest, "the chain")
        if (rows.isNotEmpty() && !full) ChainFlight(ask, rows, Modifier.fillMaxWidth().height(380.dp).clip(RoundedCornerShape(26.dp)).tour("flight", says = "${rows.size} blocks, newest ${rows.first().epoch}; tap to open the flight"), false, { full = true }, more, onFront, onOpen)
        if (newest.value != null && rows.isEmpty()) Text("This chain has no blocks yet.", color = Tet.Muted, style = Type.small)
        if (rows.isNotEmpty()) RowsCard(rows, Modifier.tour("blocks", says = "blocks " + rows.first().epoch + " down to " + rows.last().epoch)) { b -> BlockLine(b) { onOpen(b.epoch) } }
        if (next != null && rows.isNotEmpty()) SoftButton(if (busy) "Reading…" else "Older blocks", Modifier.tour("older"), small = true, enabled = !busy) { more() }
    }
}

@Composable
private fun BlockLine(b: BlockRow, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.width(66.dp)) { Text("${b.epoch}", color = Tet.Ink, style = Type.h, maxLines = 1); Text("block", color = Tet.Faint, style = Type.tiny) }
    Column(Modifier.weight(1f)) {
        Text(kinds(b.types), color = Tet.Ink, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(b.root.take(14), color = Tet.Faint, style = Type.mono, maxLines = 1)
    }
    SealDots(Seal(b.signers, b.members, b.needed, null))
}

/** "2 × Currency issue, Wallet transfer": what is in a block, the most frequent first. */
fun kinds(all: List<String>): String = all.filter { it !in ChainClient.ALWAYS }.let { types -> if (types.isEmpty()) "Nothing new" else types.groupingBy { ChainClient.kind(it) }.eachCount().entries.sortedByDescending { it.value }.joinToString { (k, n) -> if (n > 1) "$n × $k" else k } }

/** One small square for each member, filled where that member signed. */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlockScreen(ask: ChainClient, epoch: Long, onBack: (() -> Unit)?, onOpen: (Long) -> Unit) {
    val got = load(epoch) { ask.block(epoch) }
    var chosen by remember { mutableStateOf<Int?>(null) }
    val b = got.value
    Page("Block $epoch", if (b == null) "" else "${b.items.size} ${if (b.items.size == 1) "entry" else "entries"}", onBack, right = {
        if (b != null) SealPill(sealOf(b))
    }) {
        if (b == null) { Waiting(got, "the block"); return@Page }
        QuietCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Fact("Fingerprint", b.root)
            b.previous?.let { Fact("Block before", it) }
        } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (epoch > 0) SoftButton("Block ${epoch - 1}", small = true) { onOpen(epoch - 1) }
            SoftButton("Block ${epoch + 1}", small = true) { onOpen(epoch + 1) }
        }
        SealCard(sealOf(b), title = "Signed by the group", tree = MerkleView(b.layers, b.items.map { it.leaf }), chosen = chosen) { chosen = if (chosen == it) null else it }
        Text("Content", color = Tet.Ink, style = Type.head)
        RowsCard(b.items.withIndex().toList()) { (i, x) ->
            Column(Modifier.fillMaxWidth().clickable { chosen = if (chosen == i) null else i }.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(TetIcons.Link, if (chosen == i) Tet.Lime else Tet.Green)
                    Column(Modifier.weight(1f)) { Text(ChainClient.kind(x.type), color = Tet.Ink, style = Type.h); Text(x.hash.take(22), color = Tet.Faint, style = Type.mono, maxLines = 1) }
                    if (x.proven) Pill("proven", kind = PillKind.Ok) else Pill("not proven", kind = PillKind.Bad)
                }
                if (chosen == i) ChainClient.balance(x)?.let { (address, amount, sent) ->
                    Fact("Wallet", address); Fact("Has", io.vogsphere.tetnic.wallet.ui.components.Fmt.amount(amount, 9) + " coins of this group"); Fact("Payments", "$sent sent so far")
                }
                if (chosen == i) SelectionContainer {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Tet.Bg).horizontalScroll(rememberScrollState()).padding(12.dp)) {
                        Text(x.json?.let { if (it.length > 12_000) it.take(12_000) + "\n…" else it } ?: "Its content cannot be shown as text.", color = Tet.Ink, style = Type.mono)
                    }
                }
            }
        }
    }
}

@Composable
private fun Fact(what: String, says: String) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(what, color = Tet.Muted, style = Type.small, modifier = Modifier.width(96.dp))
    SelectionContainer(Modifier.weight(1f)) { Text(says, color = Tet.Ink, style = Type.mono) }
}

/** A block's signature as the one seal every screen shows. */
fun sealOf(b: Block) = Seal(b.signers, b.members, b.needed, b.verified, b.generation)
