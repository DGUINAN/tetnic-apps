package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.TetnicConnect
import io.vogsphere.tetnic.wallet.ui.components.Column24
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.HourColumns
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.Spark
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.Waiting
import io.vogsphere.tetnic.wallet.ui.components.ago
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.plainError
import io.vogsphere.tetnic.wallet.ui.components.shortNumber
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.KeyRow
import io.vogsphere.tetnic.wallet.wallet.KnownTetnic
import io.vogsphere.tetnic.wallet.wallet.ModelRow
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.Thinks
import io.vogsphere.tetnic.wallet.wallet.TokenUsage
import io.vogsphere.tetnic.wallet.wallet.WalletSend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---- usage of all my tetnics --------------------------------------------------------------------------------------------

/** One series for each tetnic over the hours they all tell; more than four are put together as "others". */
fun usageByTetnic(all: List<Pair<String, TokenUsage>>): Pair<List<String>, List<Pair<String, List<Long>>>> {
    val hours = all.maxByOrNull { it.second.hours.lastOrNull() ?: "" }?.second?.hours ?: return emptyList<String>() to emptyList()
    fun row(u: TokenUsage) = u.hours.withIndex().associate { (i, h) -> h to (u.tokensIn.getOrElse(i) { 0 } + u.tokensOut.getOrElse(i) { 0 }) }.let { m -> hours.map { m[it] ?: 0L } }
    val rows = all.map { it.first to row(it.second) }
    return hours to if (rows.size <= 4) rows else rows.take(3) + ("others" to hours.indices.map { i -> rows.drop(3).sumOf { it.second[i] } })
}

/** What all access keys of this phone did in a day, then each tetnic with its curve; a tap shows one in full. */
@Composable
fun UsageHomeScreen(usage: Map<String, TokenUsage>, keys: List<TetnicEntry>, onBack: (() -> Unit)?) {
    var open by remember { mutableStateOf<TetnicEntry?>(null) }
    open?.let { UsageScreen(it, onBack = { open = null }); return }
    val mine = keys.filter { it.token.isNotBlank() }
    Page("Usage", "the last 24 hours", onBack) {
        if (mine.isEmpty()) { Text("This phone has no access key yet.", color = Tet.Muted, style = Type.small); return@Page }
        val told = mine.mapNotNull { k -> usage[k.id]?.let { k.tokenLabel to it } }
        val (hours, rows) = usageByTetnic(told)
        QuietCard(Modifier.fillMaxWidth().tour("total", says = shortNumber(told.sumOf { (_, u) -> u.tokensIn.sum() + u.tokensOut.sum() }.toDouble()) + " tokens and " + shortNumber(told.sumOf { (_, u) -> u.calls.sum() }.toDouble()) + " calls in the last 24 hours, over " + mine.size + " keys")) {
            Figures(listOf(shortNumber(told.sumOf { (_, u) -> u.tokensIn.sum() }.toDouble()) to "tokens read", shortNumber(told.sumOf { (_, u) -> u.tokensOut.sum() }.toDouble()) to "written", shortNumber(told.sumOf { (_, u) -> u.calls.sum() }.toDouble()) to "calls"))
            if (rows.any { r -> r.second.any { it > 0 } }) HourColumns(rows.mapIndexed { i, (n, v) -> Column24(n, v, Tet.chart[i]) }, hours.map { localHour(it) }, Modifier.padding(top = 14.dp).height(190.dp))
            else Text("Nothing was used in the last 24 hours.", color = Tet.Muted, style = Type.small, modifier = Modifier.padding(top = 8.dp))
        }
        RowsCard(mine, Modifier.tour("keys", says = mine.joinToString("; ") { k -> val u = usage[k.id]; k.tokenLabel + ": " + (if (u == null) "does not answer" else "${shortNumber((u.tokensIn.sum() + u.tokensOut.sum()).toDouble())} tokens") }.take(160))) { k ->
            val u = usage[k.id]
            Row(Modifier.fillMaxWidth().clickable { open = k }.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconChip(TetIcons.Node)
                Column(Modifier.weight(1f)) {
                    Text(k.tokenLabel, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (u == null) "does not answer" else "${shortNumber((u.tokensIn.sum() + u.tokensOut.sum()).toDouble())} tokens, ${shortNumber(u.calls.sum().toDouble())} calls", color = Tet.Muted, style = Type.small)
                }
                if (u != null) Spark(u.hours.indices.map { i -> (u.tokensIn.getOrElse(i) { 0 } + u.tokensOut.getOrElse(i) { 0 }).toDouble() }, Tet.chart[0])
            }
        }
    }
}

// ---- my access keys -----------------------------------------------------------------------------------------------------

/** The access keys of this person on this tetnic, what each did, and a new one for a program or another computer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MyKeysScreen(entry: TetnicEntry, admin: Boolean, onBack: (() -> Unit)?) {
    val ask = remember(entry) { AdminClient(entry.url, entry.token) }
    var open by remember { mutableStateOf<KeyRow?>(null) }
    var making by rememberSaveable { mutableStateOf(false) }
    var turn by remember { mutableStateOf(0) }
    val keys = load(entry.id, entry.token, turn) { ask.myKeys() }
    val one = open
    when {
        making -> NewKey(entry, admin) { making = false; turn++ }
        one != null -> Page(one.label, "made ${ago(one.created)}", onBack = { open = null }, right = { if (one.self) Pill("this phone", kind = PillKind.Ok) else if (one.revoked) Pill("ended", kind = PillKind.Bad) }) {
            QuietCard(Modifier.fillMaxWidth().tour("figures", says = "${shortNumber(one.calls.toDouble())} calls, ${shortNumber(one.read.toDouble())} tokens read, ${shortNumber(one.written.toDouble())} written")) {
                Text("Last 24 hours", color = Tet.Ink, style = Type.h, modifier = Modifier.padding(bottom = 12.dp))
                Figures(listOf(shortNumber(one.calls.toDouble()) to "calls", shortNumber(one.read.toDouble()) to "tokens read", shortNumber(one.written.toDouble()) to "written"))
                one.use?.let { u -> if (one.read + one.written > 0) HourColumns(listOf(Column24("read", u.tokensIn, Tet.chart[0]), Column24("written", u.tokensOut, Tet.chart[1])), u.hours.map { localHour(it) }, Modifier.padding(top = 12.dp).height(170.dp)) }
            }
            io.vogsphere.tetnic.wallet.ui.components.MoneyCard(one.money, one.cover, Modifier.tour("money", says = "what is left on this key"))
            Text("Fingerprint ${one.hash.take(16)}", color = Tet.Faint, style = Type.mono)
        }
        else -> Page("Access keys", entry.tokenLabel, onBack, right = { MainButton("New", Modifier.tour("new"), TetIcons.Plus, small = true) { making = true } }) {
            Text("A key lets a program, an agent or another computer use this tetnic in your name.", color = Tet.Muted, style = Type.small)
            if (keys.value == null || keys.error != null) Waiting(keys, "your keys")
            val all = keys.value.orEmpty().sortedWith(compareBy({ it.revoked }, { !it.self }, { -it.created }))
            if (all.isNotEmpty()) RowsCard(all, Modifier.tour("keys", says = "${all.count { !it.revoked }} keys: " + all.joinToString("; ") { it.label }.take(160))) { k ->
                Row(Modifier.fillMaxWidth().clickable { open = k }.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(TetIcons.Key)
                    Column(Modifier.weight(1f)) {
                        Text(k.label, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${shortNumber((k.read + k.written).toDouble())} tokens today, made ${ago(k.created)}", color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        io.vogsphere.tetnic.wallet.ui.components.MoneyLine(k.money)
                    }
                    if (k.self) Pill("this phone", kind = PillKind.Ok) else if (k.revoked) Pill("ended")
                    else k.use?.let { u -> Spark(u.hours.indices.map { i -> (u.tokensIn.getOrElse(i) { 0 } + u.tokensOut.getOrElse(i) { 0 }).toDouble() }, Tet.chart[0]) }
                }
            }
        }
    }
}

private class Right(val role: String, val title: String, val about: String)
private val RIGHTS = listOf(Right("inference", "Models", "Ask the models of this tetnic"), Right("exchange", "Exchange", "Read the markets and use the exchange"),
    Right("agent", "Agent", "Use what is made for agents"), Right("memory:submit", "Memories", "Hand in memories"), Right("admin", "Administration", "Change everything here. Only for programs you trust fully."))

/** Makes a key for something else than this phone; the phone confirms it with the finger and shows the key one time. */
@Composable
private fun NewKey(entry: TetnicEntry, admin: Boolean, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var roles by remember { mutableStateOf(setOf("inference")) }
    var busy by remember { mutableStateOf<String?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var made by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf(false) }
    Page("New access key", entry.tokenLabel, onDone) {
        val key = made
        if (key != null) {
            GlowCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("The key for ${name.trim()}", color = Tet.Ink, style = Type.head)
                Text("It is shown this one time. Copy it now to where it is needed.", color = Tet.Muted, style = Type.small)
                SelectionContainer { Text(key, color = Tet.Ink, style = Type.mono) }
                MainButton(if (copied) "Copied" else "Copy", icon = TetIcons.Copy) {
                    val clip = ClipData.newPlainText("access key", key)
                    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }   // not shown in the preview of the clipboard
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip); copied = true
                }
            } }
            if (admin) Text("You find it again under Admin, All access keys; there it can be ended.", color = Tet.Muted, style = Type.small)
            SoftButton("Done") { made = null; onDone() }
            return@Page
        }
        TetField(name, "What is it for, e.g. my laptop", Modifier.tour("keyname", says = name.ifBlank { "no name yet" })) { name = it.take(60) }
        Text("What it may do", color = Tet.Ink, style = Type.h)
        RowsCard(RIGHTS.filter { admin || it.role != "admin" }, Modifier.tour("rights", says = "Chosen: " + roles.joinToString(", ") { r -> RIGHTS.firstOrNull { it.role == r }?.title ?: r })) { r ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(r.title, color = Tet.Ink, style = Type.h); Text(r.about, color = Tet.Muted, style = Type.small) }
                TetSwitch(r.role in roles) { on -> roles = if (on) roles + r.role else roles - r.role }
            }
        }
        (busy ?: said)?.let { Text(it, color = if (busy != null) Tet.Muted else Tet.Down, style = Type.small) }
        MainButton("Make the key", Modifier.tour("make"), TetIcons.Finger, enabled = name.isNotBlank() && busy == null) {
            val activity = TetnicConnect.findFragmentActivity(context)
            if (activity == null) { said = "Please close the app, open it again and try once more."; return@MainButton }
            busy = "One moment…"; said = null
            scope.launch {
                try { made = TetnicConnect.grantKeyFor(context, activity, entry.url, name, roles.toList()) { busy = it } }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { said = e.message ?: "The key could not be made. Try again." }
                finally { busy = null }
            }
        }
    }
}

// ---- who answers in the chat: models and routes -------------------------------------------------------------------------

fun iconOf(t: Thinks): ImageVector = when (t) { Thinks.Here -> TetIcons.Chip; Thinks.Outside -> TetIcons.Cloud; Thinks.Route -> TetIcons.Route; Thinks.Session -> TetIcons.Chat }
fun sayOf(t: Thinks): String = when (t) { Thinks.Here -> "thinks on this tetnic"; Thinks.Outside -> "thinks at an outside service, metered here"; Thinks.Route -> "thinks on another tetnic, metered there and here"; Thinks.Session -> "a session of yours in the playground" }

private fun hostOf(url: String): String = runCatching { java.net.URI(url.trim()).let { u -> u.host?.let { "${it.lowercase()}:${u.port}" } } }.getOrNull().orEmpty()
internal fun sameHost(a: String, b: String): Boolean = hostOf(a).let { it.isNotBlank() && it == hostOf(b) }

/** A tetnic is known by its group, whatever address it was found at: the directory keeps the first twelve characters of it. */
internal fun sameGroup(root: String, group: String): Boolean {
    val raw = runCatching { root.trim().removePrefix("0x").chunked(2).map { it.toInt(16).toByte() }.toByteArray() }.getOrNull() ?: return false
    return raw.size == 32 && group.length >= 12 && WalletSend.base58Encode(raw).startsWith(group)
}

/**
 * People say "a route to Marvin", and a tetnic that was just found is called like its machine. With one agent of its own it takes that
 * agent's name; a name that somebody gave it, or that is taken, stays.
 */
internal fun nameFor(k: KnownTetnic, taken: Collection<String>): String? {
    val machine = runCatching { java.net.URI(k.url).host }.getOrNull().orEmpty().substringBefore('.')
    val given = k.name.isNotBlank() && k.name != k.group && !k.name.equals(machine, true)
    val agent = k.models.map { it.substringBefore(" (") }.distinct().singleOrNull()?.trim().orEmpty()
    return if (given || agent.isBlank() || taken.any { it.equals(agent, true) }) null else agent.replaceFirstChar { it.uppercase() }
}

/** [ask]'s tetnic looks at [whom] and gives it a name people would say; null when it was found. */
private fun learn(ask: AdminClient, whom: TetnicEntry): String? {
    ask.find(whom.url)?.let { return it }
    runCatching {
        val all = ask.known()
        val it = all.firstOrNull { k -> sameGroup(whom.keychainRoot, k.group) || sameHost(k.url, whom.url) }
        if (it != null) nameFor(it, all.map { k -> k.name })?.let { n -> ask.rename(it.group, n) }
    }
    return null
}

/** The other half: [at] learns [whom]; null when that worked. */
private fun introduced(at: TetnicEntry, whom: TetnicEntry): String? =
    try { learn(AdminClient(at.url, at.token), whom)?.let { "${at.tokenLabel} can't reach ${whom.tokenLabel}: $it" } }
    catch (e: CancellationException) { throw e }
    catch (e: Exception) { "${whom.tokenLabel} knows ${at.tokenLabel} now. The other way round an administrator of ${at.tokenLabel} has to add it: ${plainError(e)}" }

/**
 * Who answers: the models of this tetnic, outside services it is connected to, models on other tetnics it can route to, and the
 * person's own other tetnics. An administrator also looks for new tetnics here and removes them.
 */
@Composable
fun RoutesScreen(entry: TetnicEntry, others: List<TetnicEntry>, admin: Boolean, chosen: String, onBack: (() -> Unit)?, onPick: (TetnicEntry, String) -> Unit) {
    val ask = remember(entry) { AdminClient(entry.url, entry.token) }
    val scope = rememberCoroutineScope()
    var turn by remember { mutableStateOf(0) }
    var address by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    var open by rememberSaveable { mutableStateOf("") }
    val here = load(entry.id, entry.token, turn) { ask.models() }
    val known = if (admin) load(entry.id, entry.token, turn) { ask.known() } else null
    val far = load(entry.id, others.map { it.id }) { others.filter { it.token.isNotBlank() && it.id != entry.id }.map { o -> o to runCatching { AdminClient(o.url, o.token, 8_000).models() }.getOrNull() } }

    @Composable
    fun model(m: ModelRow, on: TetnicEntry, below: String) = Row(Modifier.fillMaxWidth().clickable { onPick(on, m.id) }.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconChip(iconOf(m.thinks))
        Column(Modifier.weight(1f)) {
            Text(m.id.replaceFirstChar { it.uppercase() }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(below, color = Tet.Muted, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (on.id == entry.id && m.id == chosen) Pill("answers now", kind = PillKind.Ok)
    }

    Page("Who answers", entry.tokenLabel, onBack) {
        if (here.value == null || here.error != null) Waiting(here, "the models")
        val all = here.value.orEmpty()
        listOf(Thinks.Here to "On this tetnic", Thinks.Session to "Your sessions", Thinks.Outside to "Outside services", Thinks.Route to "Routes to other tetnics").forEach { (t, title) ->
            val some = all.filter { it.thinks == t }
            if (some.isNotEmpty()) { Text(title, color = Tet.Ink, style = Type.h, modifier = Modifier.padding(top = 4.dp)); RowsCard(some, Modifier.tour(routeTourId(title), says = some.joinToString("; ") { it.id }.take(160))) { m -> model(m, entry, m.about.ifBlank { sayOf(t) }) } }
        }
        val elsewhere = far.value.orEmpty()
        if (elsewhere.isNotEmpty()) {
            Text("Your other tetnics", color = Tet.Ink, style = Type.h, modifier = Modifier.padding(top = 4.dp))
            Text("You have a key there, so the app goes to them directly. Your memories and methods are then the ones of that tetnic.", color = Tet.Muted, style = Type.small)
            val mineWords = elsewhere.joinToString("; ") { (o, ms) -> o.tokenLabel + ": " + (ms?.joinToString(", ") { m -> m.id } ?: "does not answer") }
            RowsCard(elsewhere.flatMap { (o, ms) -> if (ms == null) listOf(o to null) else ms.map { o to it } }, Modifier.tour("mine", says = mineWords.take(160))) { (o, m) ->
                if (m != null) model(m, o, "on ${o.tokenLabel}")
                else Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { IconChip(TetIcons.Node, Tet.Faint); Column { Text(o.tokenLabel, color = Tet.Muted, style = Type.h); Text("does not answer now", color = Tet.Muted, style = Type.small) } }
            }
        }
        if (known != null) {
            Text("Tetnics that ${entry.tokenLabel} knows", color = Tet.Ink, style = Type.h, modifier = Modifier.padding(top = 4.dp))
            Text("A route lets an agent here think with a model there, while the chat, its methods and its memories stay here. Both tetnics have to know each other.", color = Tet.Muted, style = Type.small)
            if (known.error != null) Waiting(known, "the list")
            if (known.value.orEmpty().isNotEmpty()) RowsCard(known.value.orEmpty(), Modifier.tour("known", says = known.value.orEmpty().joinToString("; ") { k -> k.name.ifBlank { k.group.take(12) } }.take(160))) { k ->
                Column {
                Row(Modifier.fillMaxWidth().clickable { open = if (open == k.group) "" else k.group }.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(TetIcons.Route)
                    Column(Modifier.weight(1f)) {
                        Text(k.name.ifBlank { k.group.take(12) }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(k.models.joinToString(", ").ifBlank { "no models told" }, color = Tet.Muted, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (k.verified) "keychain checked" else "keychain not checked yet", color = if (k.verified) Tet.Green else Tet.Warn, style = Type.small)
                    }
                    Icon(if (open == k.group) TetIcons.Up else TetIcons.Down, if (open == k.group) "Close" else "Change", tint = Tet.Muted)
                }
                if (open == k.group) {
                    var name by remember(k.group, k.name) { mutableStateOf(k.name) }
                    fun change(what: () -> Unit) { scope.launch { said = try { withContext(Dispatchers.IO) { what() }; open = ""; null } catch (e: CancellationException) { throw e } catch (e: Exception) { plainError(e) }; turn++ } }
                    Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("In the chat: !route ${name.ifBlank { "name" }}", color = Tet.Muted, style = Type.small)
                        TetField(name, "name") { name = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SoftButton("Save the name", small = true, enabled = name.isNotBlank() && name.trim() != k.name) { change { ask.rename(k.group, name) } }
                            SoftButton("Remove", small = true, color = Tet.Down) { change { ask.forget(k.group) } }
                        }
                        Text("${k.url}\ngroup ${k.group}", color = Tet.Faint, style = Type.small)
                    }
                }
                }
            }
            // A tetnic of the person's own: with an administrator's key on both, one tap makes them know each other.
            val strangers = others.filter { o -> o.token.isNotBlank() && o.id != entry.id && known.value.orEmpty().none { sameHost(it.url, o.url) || sameGroup(o.keychainRoot, it.group) } }
            if (known.value != null && strangers.isNotEmpty()) RowsCard(strangers, Modifier.tour("introduce", says = strangers.joinToString("; ") { it.tokenLabel }.take(160))) { o ->
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(TetIcons.Node)
                    Column(Modifier.weight(1f)) { Text(o.tokenLabel, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("yours, not known here yet", color = Tet.Muted, style = Type.small) }
                    SoftButton("Introduce", small = true, enabled = !busy) {
                        busy = true
                        scope.launch {
                            said = try { withContext(Dispatchers.IO) { learn(ask, o)?.let { "${entry.tokenLabel} can't reach ${o.tokenLabel}: $it" } ?: introduced(o, entry) } }
                                catch (e: CancellationException) { throw e } catch (e: Exception) { plainError(e) }
                            busy = false; turn++
                        }
                    }
                }
            }
            QuietCard(Modifier.fillMaxWidth().tour("look", says = address.ifBlank { "no address typed" })) { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TetField(address, "https://host:port") { address = it }
                said?.let { Text(it, color = Tet.Down, style = Type.small) }
                SoftButton(if (busy) "Looking…" else "Look there", icon = TetIcons.Search, small = true, enabled = address.isNotBlank() && !busy) {
                    busy = true
                    scope.launch { said = try { withContext(Dispatchers.IO) { ask.find(address) }.also { if (it == null) address = "" } } catch (e: CancellationException) { throw e } catch (e: Exception) { plainError(e) }; busy = false; turn++ }
                }
            } }
        }
    }
}

/** Jag's tour step for a group on the "Who answers" page: one step per group. */
private fun routeTourId(title: String) = when (title) {
    "On this tetnic" -> "here"
    "Your sessions" -> "sessions"
    "Outside services" -> "outside"
    "Routes to other tetnics" -> "routes"
    else -> "group"
}
