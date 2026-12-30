package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.horizontalScroll
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.Markdown
import io.vogsphere.tetnic.wallet.ui.components.MarkdownText
import io.vogsphere.tetnic.wallet.ui.components.MemoryWebPage
import io.vogsphere.tetnic.wallet.ui.components.PageHead
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.Segments
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.WithLinks
import io.vogsphere.tetnic.wallet.ui.components.memoryPage
import io.vogsphere.tetnic.wallet.ui.components.openBrowser
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.MemoryClient
import io.vogsphere.tetnic.wallet.wallet.MemoryLine
import io.vogsphere.tetnic.wallet.wallet.MemorySession
import io.vogsphere.tetnic.wallet.wallet.MemoryStart
import io.vogsphere.tetnic.wallet.wallet.MemoryText
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The memories that the chosen tetnic's access key may read: a search, the ones somebody marked as important, and the sessions
 * they were written in. Unfolded, the open memory stands beside the list.
 */
@Composable
fun MemoriesScreen(entry: TetnicEntry?, wide: Boolean, first: String? = null, onFirstSeen: () -> Unit = {}, onScan: () -> Unit) {
    if (entry == null || entry.token.isBlank()) {
        Column(Modifier.fillMaxSize().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Memories", color = Tet.Ink, style = Type.page)
            Text("Memories are read with an access key, and this phone has none for this tetnic yet.", color = Tet.Muted, style = Type.small)
            MainButton("Scan a code", icon = TetIcons.Scan) { onScan() }
        }
        return
    }
    key(entry.id) {
        // The memories that were opened one after the other, as a browser keeps them: back goes to the one before.
        var way by rememberSaveable { mutableStateOf(listOf<String>()) }
        LaunchedEffect(first) { if (first != null) { way = way + first; onFirstSeen() } }
        val id = way.lastOrNull()
        val follow: (String) -> Unit = { if (it != id) way = way + it }
        val words = rememberSaveable { mutableStateOf("") }
        val scope = rememberSaveable { mutableStateOf(0) }
        val ask = remember(entry.url, entry.token) { MemoryClient(entry.url, entry.token) }
        BackHandler(enabled = way.size > if (wide) 1 else 0) { way = way.dropLast(1) }
        if (wide) Row(Modifier.fillMaxSize()) {
            MemoryList(ask, words, scope, id, { way = listOf(it) }, Modifier.weight(1f))
            Box(Modifier.padding(horizontal = 18.dp).width(1.dp).fillMaxHeight().background(Tet.Line))
            if (id == null) Box(Modifier.weight(1.25f).fillMaxHeight(), contentAlignment = Alignment.Center) { Text("Choose a memory to read it here.", color = Tet.Muted, style = Type.small) }
            else key(id) { OpenMemory(entry, ask, id, if (way.size > 1) ({ way = way.dropLast(1) }) else null, follow, Modifier.weight(1.25f)) }
        } else {
            // The list stays in place underneath, so that coming back finds the same search and the same spot.
            Box(Modifier.fillMaxSize()) {
                MemoryList(ask, words, scope, id, { way = listOf(it) }, Modifier.fillMaxSize().alpha(if (id == null) 1f else 0f), enabled = id == null)
                if (id != null) key(id) { OpenMemory(entry, ask, id, { way = way.dropLast(1) }, follow, Modifier.fillMaxSize()) }
            }
        }
    }
}

private val scopes = listOf("All" to "own", "This key" to "token", "Shared" to "common")

@Composable
private fun MemoryList(ask: MemoryClient, wordsKept: MutableState<String>, scopeKept: MutableState<Int>, open: String?, onOpen: (String) -> Unit, modifier: Modifier, enabled: Boolean = true) {
    var words by wordsKept
    var scope by scopeKept
    var found by remember { mutableStateOf<List<MemoryLine>?>(null) }
    var important by remember { mutableStateOf<List<MemoryLine>>(emptyList()) }
    var sessions by remember { mutableStateOf<List<MemorySession>>(emptyList()) }
    var session by remember { mutableStateOf<MemorySession?>(null) }
    var ofSession by remember { mutableStateOf<List<MemoryLine>?>(null) }
    var starts by remember { mutableStateOf<List<MemoryStart>>(emptyList()) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var newest by remember { mutableStateOf<List<MemoryLine>>(emptyList()) }
    var allNewest by rememberSaveable { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        error = quietly {
            important = withContext(Dispatchers.IO) { ask.important() }
            sessions = withContext(Dispatchers.IO) { ask.sessions() }.filter { it.memories > 0 }
        }
        // A tetnic without pages to begin at is no error.
        try { starts = withContext(Dispatchers.IO) { ask.starts() } } catch (e: CancellationException) { throw e } catch (e: Exception) { }
        // The newest ones: a tetnic from before this list has none to give, and that is no error either.
        try { newest = withContext(Dispatchers.IO) { ask.recent() } ?: emptyList() } catch (e: CancellationException) { throw e } catch (e: Exception) { }
        ready = true
    }
    LaunchedEffect(words.trim(), scope) {
        val w = words.trim()
        if (w.length < 2) { found = null; return@LaunchedEffect }
        delay(350)
        error = quietly { found = withContext(Dispatchers.IO) { ask.search(w, scopes[scope].second) } }
    }
    LaunchedEffect(session) {
        ofSession = null
        session?.let { s -> error = quietly { ofSession = withContext(Dispatchers.IO) { ask.session(s.id) } } }
    }

    Column(modifier.verticalScroll(rememberScrollState(), enabled = enabled).padding(top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Memories", color = Tet.Ink, style = Type.page)
        TetField(words, "Search the memories", Modifier.tour("search", says = words.ifBlank { "nothing typed yet" })) { if (enabled) { words = it; session = null } }
        val list = found
        val s = session
        if (words.trim().length >= 2) Segments(scopes.map { it.first }, scope, Modifier.tour("scope", says = "Searching: " + scopes[scope].first)) { scope = it }
        error?.let { Text(it, color = Tet.Down, style = Type.small) }
        val pick: (String) -> Unit = { if (enabled) onOpen(it) }
        when {
            words.trim().length >= 2 -> when {
                list == null -> if (error == null) Text("Searching…", color = Tet.Muted, style = Type.small)
                list.isEmpty() -> Text("No memory speaks of this.", color = Tet.Muted, style = Type.small)
                else -> list.forEach { MemoryCard(it, it.id == open) { pick(it.id) } }
            }
            s != null -> {
                PageHead(s.summary.ifBlank { "Session" }, "last used ${clock(s.active)}", { session = null })
                ofSession?.forEach { MemoryCard(it, it.id == open) { pick(it.id) } } ?: if (error == null) Text("Reading…", color = Tet.Muted, style = Type.small) else Unit
            }
            !ready -> Text("Reading…", color = Tet.Muted, style = Type.small)
            else -> {
                if (starts.isNotEmpty()) {
                    Text("Start here", color = Tet.Ink, style = Type.h)
                    // The group tags its starting pages ("import", "wake-up"): with more than one tag, a choice of them.
                    val tags = MemoryClient.tagsOf(starts)
                    if (tags.size > 1) Segments(listOf("All") + tags.map { it.replace('-', ' ') }, tags.indexOf(tag) + 1, Modifier.horizontalScroll(rememberScrollState())) { tag = tags.getOrNull(it - 1) }
                    RowsCard(MemoryClient.startsOf(starts, tag), Modifier.tour("starts", says = MemoryClient.startsOf(starts, tag).joinToString("; ") { x -> x.name.replace('-', ' ') }.take(160))) { x ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { pick(x.id) }.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconChip(TetIcons.Book, if (x.id == open) Tet.Lime else Tet.Green)
                            Text(x.name.replace('-', ' ').replaceFirstChar { it.uppercase() }, color = Tet.Ink, style = Type.body, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Icon(TetIcons.Right, null, tint = Tet.Muted, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                if (newest.isNotEmpty()) Column(Modifier.tour("newest", says = newest.size.toString() + " of the newest memories")) {
                    Text("Newest", color = Tet.Ink, style = Type.h)
                    (if (allNewest) newest else newest.take(5)).forEach { MemoryCard(it, it.id == open) { pick(it.id) } }
                    if (!allNewest && newest.size > 5) SoftButton("Show ${newest.size - 5} more", small = true) { allNewest = true }
                }
                if (important.isNotEmpty()) Column(Modifier.tour("important", says = important.size.toString() + " marked important")) {
                    Text("Important", color = Tet.Ink, style = Type.h)
                    important.forEach { MemoryCard(it, it.id == open) { pick(it.id) } }
                }
                if (sessions.isNotEmpty()) {
                    Text("By session", color = Tet.Ink, style = Type.h)
                    RowsCard(sessions, Modifier.tour("sessions", says = sessions.joinToString("; ") { x -> (x.summary.ifBlank { "a session" } + " (" + x.memories + ")") }.take(160))) { x ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { session = x }.padding(vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(x.summary.ifBlank { "Session of ${clock(x.active)}" }, color = Tet.Ink, style = Type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(if (x.memories == 1) "1 memory" else "${x.memories} memories", color = Tet.Muted, style = Type.small)
                            }
                            Icon(TetIcons.Right, null, tint = Tet.Muted, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                if (starts.isEmpty() && newest.isEmpty() && important.isEmpty() && sessions.isEmpty() && error == null)
                    Text("Nothing is marked as important yet. Search for a word to find what the group knows.", color = Tet.Muted, style = Type.small)
            }
        }
    }
}

@Composable
private fun MemoryCard(m: MemoryLine, chosen: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(if (chosen) Tet.CardHi else Tet.Card).border(1.dp, if (chosen) Tet.Green.copy(alpha = 0.5f) else Tet.Line, shape)
        .clickable(role = Role.Button, onClick = onClick).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (m.shared != null || m.important != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            m.shared?.let { Pill(if (it) "Shared" else "This key", icon = if (it) TetIcons.Node else TetIcons.Lock) }
            m.important?.let { Pill("Important ${"%.2f".format(java.util.Locale.US, it)}", kind = PillKind.Ok) }
        }
        if (m.title.isNotBlank()) Text(m.title, color = Tet.Ink, style = Type.h, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (m.begins.isNotBlank()) Text(m.begins, color = if (m.title.isBlank()) Tet.Ink else Tet.Muted, style = Type.small, maxLines = 3, overflow = TextOverflow.Ellipsis)
        val below = listOf(m.reason, m.author, clock(m.written)).filter { it.isNotBlank() }.joinToString(" · ")
        if (below.isNotBlank()) Text(below, color = Tet.Faint, style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A memory as a page: its links lead on to other memories and to the web, and below stands what links to it. */
@Composable
private fun OpenMemory(entry: TetnicEntry, ask: MemoryClient, id: String, onBack: (() -> Unit)?, onFollow: (String) -> Unit, modifier: Modifier) {
    var text by remember { mutableStateOf<MemoryText?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var web by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(Unit) { error = quietly { text = withContext(Dispatchers.IO) { ask.read(id) } } }
    BackHandler(enabled = web) { web = false }
    val t = text
    val by = listOf(t?.author.orEmpty(), clock(t?.written.orEmpty())).filter { it.isNotBlank() }.joinToString(" · ")
    if (web) Column(modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHead("Memory", "as a page of ${entry.tokenLabel}", { web = false }) { SoftButton("Browser", icon = TetIcons.Open, small = true) { openBrowser(context, memoryPage(entry.url, id)) } }
        MemoryWebPage(entry.url, entry.token, id, Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(18.dp)))
        return
    }
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onBack != null) PageHead("Memory", by, onBack)
        if (t != null && t.title.isNotBlank()) Text(t.title, color = Tet.Ink, style = Type.big, modifier = Modifier.padding(top = if (onBack == null) 6.dp else 0.dp))
        if (onBack == null && by.isNotBlank()) Text(by, color = Tet.Muted, style = Type.small)
        error?.let { Text(it, color = Tet.Down, style = Type.small) }
        if (t == null) { if (error == null) Text("Reading…", color = Tet.Muted, style = Type.small) }
        // The head block is hidden and the title is shown above it (Claude, app 31, 2026-12-20: an opened memory began
        // with its raw "---" head, "CLEANED COPY: original machine…"). The bytes the proof covers are NOT touched here:
        // the id under the text is the record's own, and the seal is over what the chain holds, not what this screen prints.
        else if (t.mime.startsWith("text/") || t.mime.isBlank())
            WithLinks(onFollow, t.titles) { SelectionContainer { MarkdownText(MemoryClient.withoutTitle(t.body), wrapped = true) } }
        else Text("This memory is not text (${t.mime}); the phone cannot show it.", color = Tet.Muted, style = Type.small)
        if (t != null && t.from.isNotEmpty()) {
            Text("What links here", color = Tet.Ink, style = Type.h, modifier = Modifier.padding(top = 6.dp))
            RowsCard(t.from) { l ->
                Row(Modifier.fillMaxWidth().clickable { onFollow(l.id) }.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(l.title.ifBlank { Markdown.linkName("memory://${l.id}").replaceFirstChar { it.uppercase() } }, color = Tet.Green, style = Type.body); if (l.author.isNotBlank()) Text(l.author, color = Tet.Muted, style = Type.small) }
                    Icon(TetIcons.Right, null, tint = Tet.Muted, modifier = Modifier.size(20.dp))
                }
            }
        }
        if (t != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("Web view", icon = TetIcons.Globe, small = true) { web = true }
            SoftButton("Browser", icon = TetIcons.Open, small = true) { openBrowser(context, memoryPage(entry.url, id)) }
        }
        Text("${id.take(16)}…", color = Tet.Faint, style = Type.mono)
    }
}

/** Runs [work]; what went wrong comes back as a sentence, or null. */
private suspend fun quietly(work: suspend () -> Unit): String? = try { work(); null }
    catch (e: CancellationException) { throw e }
    catch (e: MemoryClient.Refused) { when (e.status) {
        401, 403 -> "This access key is not valid on this tetnic any more. Scan a new code."
        404 -> "This memory is not here, or it belongs to another access key."
        else -> "The tetnic could not answer (${e.status})."
    } }
    catch (e: java.io.IOException) { "This tetnic cannot be reached. Is the phone online?" }
    catch (e: Exception) { "The tetnic answered something this app does not understand." }

/** "2026-12-16T04:26:53.973Z" as "16 Dec, 12:26" on this phone's clock; "" when there is no time. */
internal fun clock(utc: String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String = runCatching {
    java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm", java.util.Locale.US).format(java.time.Instant.parse(utc).atZone(zone))
}.getOrDefault("")
