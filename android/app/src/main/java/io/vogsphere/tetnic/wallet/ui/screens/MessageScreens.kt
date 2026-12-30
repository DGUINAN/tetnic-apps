package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.ui.platform.LocalContext
import io.vogsphere.tetnic.wallet.wallet.TetnicStore
import io.vogsphere.tetnic.wallet.wallet.Connections
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.Section
import io.vogsphere.tetnic.wallet.ui.components.Segments
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.Tiles
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.Waiting
import io.vogsphere.tetnic.wallet.ui.components.ago
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.plainError
import io.vogsphere.tetnic.wallet.ui.components.rate
import io.vogsphere.tetnic.wallet.ui.components.shortNumber
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.Conversation
import io.vogsphere.tetnic.wallet.wallet.EngineNow
import io.vogsphere.tetnic.wallet.wallet.Peer
import io.vogsphere.tetnic.wallet.wallet.Runners
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The conversations as the concept shows them ("Chats | Running | Agents", one card each), messages to a conversation, and
 * what the tetnic says about itself at this moment: its engine, the last minute, the connections to its group.
 * Nothing here is counted by the app: a figure the tetnic does not give is not shown.
 */

/** Where a conversation of this kind thinks, when its kind says it. An agent can think anywhere, so nothing is said for it. */
fun thinksOf(kind: String): Pair<ImageVector, String>? = when (kind) {
    "proxy" -> TetIcons.Cloud to "Thinks outside"
    "route" -> TetIcons.Route to "Thinks elsewhere"
    "completions" -> TetIcons.Chip to "Thinks here"
    else -> null
}

/** The concept's three views of one list: 0 chats (all that is no agent), 1 what runs now, 2 agents. */
fun inSegment(c: Conversation, segment: Int): Boolean = when (segment) { 0 -> c.kind != "playground"; 1 -> c.running; else -> c.kind == "playground" }

/** Why a message was not taken, in the tetnic's own words when it gave some. */
fun messageRefusal(status: Int, says: String?): String =
    says?.trim()?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }?.let { if (it.endsWith(".")) it else "$it." }
        ?: when (status) { 403 -> "Your key may not write to this conversation."; 401 -> "This access key is not valid on this tetnic any more."; 404 -> "This tetnic takes no messages yet. It needs a newer version."; else -> "The tetnic could not take the message." }

/** A line to write and its Send. [send] runs off the main thread and throws when the tetnic says no. */
@Composable
internal fun MessageBox(hint: String, onClose: () -> Unit, send: (String) -> Unit) {
    val go = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    TetField(text, hint, Modifier.fillMaxWidth(), focus = true) { text = it; said = null }
    said?.let { (words, good) -> Text(words, color = if (good) Tet.Green else Tet.Down, style = Type.small) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MainButton(if (busy) "Sending…" else "Send", small = true, enabled = !busy && text.isNotBlank()) {
            busy = true
            val words = text.trim()
            go.launch {
                said = try { withContext(Dispatchers.IO) { send(words) }; text = ""; "Sent. The model reads it when its next turn begins." to true }
                    catch (e: CancellationException) { throw e }
                    catch (e: AdminClient.Refused) { messageRefusal(e.status, e.says) to false }
                    catch (e: Exception) { plainError(e) to false }
                busy = false
            }
        }
        SoftButton("Close", small = true, onClick = onClose)
    }
}

/** [all]: every conversation of this tetnic, for an administrator; else those of this key and of its owner's other keys. */
@Composable
fun ConversationsScreen(entry: TetnicEntry, all: Boolean, onBack: (() -> Unit)?) {
    val ask = remember(entry.id, entry.token) { AdminClient(entry.url, entry.token) }
    val got = load(entry.id, entry.url, all, everyMs = 5000) { ask.conversations(all) }
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    var writing by rememberSaveable { mutableStateOf<String?>(null) }
    Page(if (all) "All conversations" else "Conversations", if (all) "Everything that runs on ${entry.tokenLabel}" else "Yours on ${entry.tokenLabel}", onBack) {
        Waiting(got, "the conversations")
        val list = got.value ?: return@Page
        // Opens on what runs, when something does.
        val segment = picked ?: if (list.any { it.running }) 1 else 0
        Segments(listOf("Chats", "Running", "Agents"), segment, Modifier.tour("segments", says = listOf("Chats", "Running", "Agents")[segment] + " shown")) { picked = it }
        val shown = list.filter { inSegment(it, segment) }.sortedWith(compareByDescending<Conversation> { it.running }.thenByDescending { it.lastSeen })
        if (shown.isEmpty()) {
            Text(when (segment) { 1 -> "Nothing runs at this moment."; 2 -> "No agent lives here. An agent starts under Manage, Agents."; else -> "No chat was here lately." }, color = Tet.Muted, style = Type.small)
            return@Page
        }
        Column(Modifier.tour("cards", says = "${shown.size} here, the working ones first")) {
            Tiles(shown.mapIndexed { i, c -> { mod: Modifier -> key(c.id.ifBlank { "row $i" }) {
                SessionCard(c, ask, c.id.isNotBlank() && writing == c.id, mod) { writing = if (it) c.id else null }
            } } }, least = 330, most = 2)
        }
    }
}

@Composable
private fun SessionCard(c: Conversation, ask: AdminClient, writing: Boolean, modifier: Modifier, onWrite: (Boolean) -> Unit) {
    val body: @Composable () -> Unit = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                IconChip(iconOfKind(c.kind), if (c.running) Tet.Green else Tet.Muted)
                // Alive: a small light on the picture.
                if (c.running) Box(Modifier.align(Alignment.TopEnd).size(11.dp).background(Tet.Green, CircleShape).border(2.dp, Tet.Card, CircleShape))
            }
            Column(Modifier.weight(1f)) {
                Text(c.title.ifBlank { "No model yet" }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(c.model.takeIf { it.isNotBlank() && it != c.title }, if (c.running) "working now" else if (c.lastSeen > 0) "active ${ago(c.lastSeen)}" else null).joinToString(", "),
                    color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Pill(sayOfKind(c.kind), kind = if (c.running) PillKind.Ok else PillKind.Quiet)
        }
        // Real key names are long: one line, without the tail that names the approval.
        Runners.shortKeyName(c.keyName).let { if (it.isNotBlank()) Text(it, color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Text(conversationLine(c).ifBlank { "Nothing counted yet" }, color = Tet.Faint, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { thinksOf(c.kind)?.let { (icon, says) -> Pill(says, icon = icon) } }
            // Only a conversation the tetnic gave a handle to can be written to.
            if (c.id.isNotBlank() && !writing) SoftButton("Send a message", Modifier.tour("send", says = "write to ${c.title.ifBlank { "this conversation" }}"), small = true) { onWrite(true) }
        }
        if (writing) MessageBox("Write to ${c.title.ifBlank { "this conversation" }}", { onWrite(false) }) { ask.sendMessage(c.id, it) }
    } }
    if (c.running) GlowCard(modifier.fillMaxWidth()) { body() } else QuietCard(modifier.fillMaxWidth()) { body() }
}

/** What the keys of this person wrote to conversations here, and whether the model has read it. */
@Composable
fun MessagesScreen(entry: TetnicEntry, onBack: (() -> Unit)?) {
    val ask = remember(entry.id, entry.token) { AdminClient(entry.url, entry.token) }
    val got = load(entry.id, entry.url, everyMs = 5000) { ask.messages() }
    var replying by rememberSaveable { mutableStateOf<String?>(null) }
    var which by rememberSaveable { mutableStateOf(0) }
    Page("Messages", "To conversations on ${entry.tokenLabel}", onBack) {
        Waiting(got, "the messages")
        val list = got.value ?: return@Page
        if (list.isEmpty()) { Text("No messages yet. Write one from a conversation: Manage, Conversations, Send a message.", color = Tet.Muted, style = Type.small); return@Page }
        val waiting = list.count { !it.delivered }
        Row(Modifier.tour("state", says = (if (waiting == 0) "all read by the model" else "$waiting waiting") + ", ${list.size} in all"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (waiting == 0) "all read by the model" else "$waiting waiting", kind = if (waiting == 0) PillKind.Quiet else PillKind.Ok)
            Pill("${list.size} in all")
        }
        // The direction, when the tetnic says it: a choice on top, and each row says and shows it.
        val toYou = list.count { it.toMe == true }
        val fromYou = list.count { it.toMe == false }
        if (toYou > 0 && fromYou > 0) Segments(listOf("All", "To you $toYou", "From you $fromYou"), which, Modifier.tour("direction", says = listOf("All", "To you", "From you")[which])) { which = it }
        val shown = Runners.inDirection(list, if (toYou > 0 && fromYou > 0) which else 0)
        Column(Modifier.tour("list", says = "${shown.size} messages, newest first")) {
        shown.sortedByDescending { it.sent }.forEach { m ->
            val k = m.conversation + "/" + m.id
            key(k) { QuietCard(Modifier.fillMaxWidth().widthIn(max = 640.dp)) { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(if (m.toMe == false) TetIcons.Send else TetIcons.Mail, if (m.toMe == true) Tet.Teal else if (m.delivered) Tet.Muted else Tet.Green)
                    Column(Modifier.weight(1f)) {
                        Text(Runners.shortKeyName(m.from).ifBlank { "A key" }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(when (m.toMe) { true -> "To you"; false -> "From you"; null -> null }, if (m.sent > 0) ago(m.sent) else null, m.kind.takeIf { it.isNotBlank() && it != "message" }).joinToString(", "), color = Tet.Muted, style = Type.small, maxLines = 1)
                    }
                    Pill(if (m.delivered) "read by the model" else "waiting", kind = if (m.delivered) PillKind.Quiet else PillKind.Ok)
                }
                Text(m.text, color = Tet.Ink, style = Type.body)
                if (replying == k) MessageBox("Write more to this conversation", { replying = null }) { ask.replyMessage(m.conversation, m.id, it) }
                else SoftButton("Reply", Modifier.tour("reply"), small = true) { replying = k }
            } } }
        }
        }
    }
}

// ---- what the tetnic says about itself -----------------------------------------------------------------------------------

/** The engine in one line: its state, who is answered and who waits. */
fun engineLine(e: EngineNow): String = when {
    !e.available -> "This tetnic thinks with outside services"
    e.error != null -> "The engine does not answer"
    else -> listOfNotNull(e.state.takeIf { it.isNotBlank() },
        e.busy?.let { if (it == 0L) "nobody is answered now" else if (it == 1L) "1 is answered now" else "$it are answered now" },
        e.waiting?.takeIf { it > 0 }?.let { "$it waiting" }, e.seats?.let { if (it == 1L) "1 seat" else "$it seats" }).joinToString(", ")
}

/** The word on the card. A tetnic without an engine of its own is not down: it thinks outside. Red is for an engine that is there and fails. */
fun engineMark(e: EngineNow, answered: Boolean = true): String = when { !answered -> "no answer"; !e.available -> "outside"; e.error != null -> "down"; else -> "up" }

/** Its speeds of the last hour. A speed the tetnic did not measure is left out. */
fun engineFigures(e: EngineNow): List<Pair<String, String>> = listOfNotNull(
    e.decode?.takeIf { it > 0 }?.let { rate(it) to "tokens a second written" },
    e.prefill?.takeIf { it > 0 }?.let { rate(it) to "a second read" })

/** The engine of the chosen tetnic, asked every few seconds. A tetnic that does not tell shows no card. */
@Composable
fun EngineCard(entry: TetnicEntry, modifier: Modifier = Modifier) {
    val got = load(entry.id, entry.token, everyMs = 5000) { AdminClient(entry.url, entry.token, 8_000).engineNow() }
    val e = got.value ?: return
    // The last answer stays on the page; when no new one comes, the card must not go on saying "up".
    val mark = engineMark(e, got.error == null)
    val up = mark == "up"; val outside = mark == "outside"
    QuietCard(modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconChip(if (outside) TetIcons.Cloud else TetIcons.Chip, if (up) Tet.Green else if (outside) Tet.Muted else Tet.Down)
            Column(Modifier.weight(1f)) {
                Text(e.model.ifBlank { if (outside) "No engine here" else "Engine" }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (got.error != null) "No answer at this moment" else engineLine(e), color = Tet.Muted, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Pill(mark, kind = if (up) PillKind.Ok else if (outside) PillKind.Quiet else PillKind.Bad)
        }
        val figures = engineFigures(e)
        if (up && figures.isNotEmpty()) { Spacer(Modifier.height(12.dp)); Figures(figures) }
    }
}

/** When a peer was last heard: the tetnic gives a time, or how long ago. */
fun heardAt(p: Peer, now: Long = System.currentTimeMillis()): Long? = p.since?.takeIf { it > 0 }?.let { if (it > 100_000_000_000L) it else now - it }

/** The last minute as the tetnic counts it, and its connections to the group. For an administrator; part of the Live page. */
@Composable
fun LiveMore(entry: TetnicEntry) {
    val ask = remember(entry.id, entry.token) { AdminClient(entry.url, entry.token, 8_000) }
    val live = load(entry.id, entry.token, "minute", everyMs = 3000) { ask.liveNow() }.value
    val con = load(entry.id, entry.token, "peers", everyMs = 4000) { ask.connections() }.value
    if (live != null) {
        Section("The last minute")
        QuietCard(Modifier.fillMaxWidth()) { Figures(listOf(
            shortNumber(live.read.minute.toDouble()) to "tokens read", shortNumber(live.written.minute.toDouble()) to "tokens written",
            shortNumber(live.cached.minute.toDouble()) to "from the cache", "${live.turnsRunning}" to "turns running",
            shortNumber(live.routesOut.minute.toDouble()) to "routed out", shortNumber(live.errors.minute.toDouble()) to "failed")) }
    }
    // Two reads make a rate: the one before the newest is kept beside it.
    var reads by remember(entry.id) { mutableStateOf<Pair<Connections?, Connections?>>(null to null) }
    if (con != null && con !== reads.second) reads = reads.second to con
    val before = reads.first
    val ms = if (con != null && before != null) con.at - before.at else 0L
    val context = LocalContext.current
    // The keys this phone holds for this tetnic, by the fingerprint the tetnic shows: so a visitor has a name where the phone knows it.
    val names = remember(entry.url) { runCatching { TetnicStore(context).all().filter { it.url.trimEnd('/') == entry.url.trimEnd('/') && it.token.isNotBlank() }
        .associate { Runners.fingerprintOf(it.token) to it.tokenLabel } }.getOrDefault(emptyMap()) }
    if (con != null) {
        Section("Connections to the group")
        if (con.peers.isEmpty()) Text("This tetnic names no other member.", color = Tet.Muted, style = Type.small)
        else RowsCard(con.peers) { p ->
            // The states the tetnic knows: offline, authenticating, recovering, syncing, done_syncing, online.
            val good = p.state == "online"
            val was = before?.peers?.firstOrNull { it.member == p.member }
            Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(if (good) Tet.Green else if (p.state == "offline") Tet.Down else Tet.Warn, CircleShape))
                Column(Modifier.weight(1f)) {
                    Text(p.member.ifBlank { "A member" }, color = Tet.Ink, style = Type.mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(p.endpoint.takeIf { it.isNotBlank() }, heardAt(p)?.let { "heard ${ago(it)}" }).joinToString(", ").ifBlank { "never heard yet" }, color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Runners.carriedLine(p.received, p.sent, was?.received, was?.sent, ms)?.let { Text(it, color = Tet.Muted, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
                Pill(p.state.replace('_', ' ').ifBlank { "?" }, kind = if (good) PillKind.Ok else if (p.state == "offline") PillKind.Bad else PillKind.Warn)
            }
        }
        Section("Over the web")
        val webIn = con.webIn; val webOut = con.webOut
        if (webIn == null && webOut == null)
            Text((con.web?.let { if (it == 1L) "1 web connection. " else "$it web connections. " } ?: "") + "This tetnic does not count bytes yet.", color = Tet.Muted, style = Type.small)
        else {
            val rin = Runners.rate(webIn, before?.webIn, ms); val rout = Runners.rate(webOut, before?.webOut, ms)
            QuietCard(Modifier.fillMaxWidth()) { Figures(listOfNotNull(
                con.web?.let { "$it" to if (it == 1L) "connection" else "connections" },
                rin?.let { Runners.rateText(it) to "coming in" }, rout?.let { Runners.rateText(it) to "going out" },
                webIn?.let { Runners.bytesText(it) to "in, in all" }, webOut?.let { Runners.bytesText(it) to "out, in all" })) }
            if (con.visitors.isNotEmpty()) RowsCard(con.visitors.take(12)) { v ->
                val was = before?.visitors?.firstOrNull { it.fingerprint == v.fingerprint }
                val noKey = v.fingerprint == "none" || v.fingerprint.isBlank()
                val name = if (noKey) "Without a key" else names[v.fingerprint]?.takeIf { it.isNotBlank() }
                Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(if (noKey) TetIcons.Globe else TetIcons.Key, if (name != null && !noKey) Tet.Green else Tet.Muted)
                    Column(Modifier.weight(1f)) {
                        if (name != null) Text(name, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!noKey) Text(v.fingerprint, color = if (name == null) Tet.Ink else Tet.Muted, style = Type.mono, maxLines = 1)
                        Runners.carriedLine(v.bytesIn, v.bytesOut, was?.bytesIn, was?.bytesOut, ms)?.let { Text(it, color = Tet.Muted, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
            if (con.visitors.size > 12) Text("${con.visitors.size - 12} more keys carried less.", color = Tet.Muted, style = Type.small)
            Text("Counted since this tetnic started.", color = Tet.Faint, style = Type.small)
        }
    }
}
