package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import io.vogsphere.tetnic.wallet.ui.components.Spark
import io.vogsphere.tetnic.wallet.ui.components.Section
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.PhoneAndroid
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.components.Fmt
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.GroupEmblem
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.Loaded
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.PadButton
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.mix
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.KeptBy
import io.vogsphere.tetnic.wallet.wallet.Purse
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.WalletClient
import io.vogsphere.tetnic.wallet.wallet.WalletStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The wallets of this person, of both kinds. The picture and its colour stand wherever a wallet does: in the list, on its page and
 * on the last page before a payment.
 */

val KeptBy.ink: Color get() = if (this == KeptBy.Phone) Tet.Lime else Tet.Teal

/** A phone for a key that is only on this phone, the ring of a group for one that a tetnic keeps. */
@Composable
fun KeptMark(by: KeptBy, size: Dp = 42.dp) =
    Box(Modifier.size(size).background(mix(by.ink, Tet.Card, 0.18f), RoundedCornerShape(size * 0.31f)).semantics { contentDescription = if (by == KeptBy.Phone) "Key on this phone" else "Key kept by a tetnic" },
        contentAlignment = Alignment.Center) {
        if (by == KeptBy.Phone) Icon(TetIcons.Phone, null, tint = mix(by.ink, Tet.Ink, 0.75f), modifier = Modifier.size(size * 0.55f)) else GroupEmblem(Modifier.size(size * 0.76f))
    }

/** The same as a word beside the picture. [where] is the name of the tetnic. */
@Composable
fun KeptLine(by: KeptBy, where: String, modifier: Modifier = Modifier) =
    Row(modifier.clip(RoundedCornerShape(50)).background(mix(by.ink, Tet.Card, 0.14f)).border(1.dp, by.ink.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(start = 5.dp, end = 13.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        KeptMark(by, 26.dp)
        Text(keptWords(by, where), color = Tet.Ink, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

fun keptWords(by: KeptBy, where: String) = if (by == KeptBy.Phone) "On this phone" else "Kept by $where"

/** Beginning and end of an address: what people compare. */
/** The wallet's own letters, from behind the group to the end: an address begins alike for all wallets of a group. */
fun shortAddress(a: String): String = a.removePrefix("b58:").let { if (it.length <= GROUP_PARTS * 4 + 14) it else it.substring(GROUP_PARTS * 4).take(6) + "…" + it.takeLast(6) }

/** All wallets of the groups this phone has a key for. A tetnic that does not answer leaves its place empty and says so in [WalletsOf.troubles]. */
data class WalletsOf(val all: List<Purse>, val troubles: Map<String, String>)

/** The new list, and the wallets of the tetnics that did not answer this time as they were before. */
fun keepWhatWasThere(before: WalletsOf?, now: WalletsOf): WalletsOf =
    if (before == null || now.troubles.isEmpty()) now
    else now.copy(all = now.all.map { p -> if (p.known) p else before.all.firstOrNull { it.address == p.address } ?: p } +
        before.all.filter { p -> p.tetnic in now.troubles && now.all.none { it.address == p.address } })

/** [offline] names the wallets on this phone without asking a tetnic: they stay on the page when none of their group answers. */
fun readWallets(mine: List<TetnicEntry>, phone: (TetnicEntry) -> List<Purse>, offline: (TetnicEntry) -> List<Purse> = { emptyList() }): WalletsOf {
    val troubles = LinkedHashMap<String, String>()
    val groups = HashSet<String>()
    val all = mine.parallelStream().map { e ->
        e to runCatching { WalletClient(e).kept() }
    }.toList().flatMap { (e, got) ->
        got.exceptionOrNull()?.let { troubles[e.id] = (it as? WalletClient.Refused)?.message ?: "This tetnic cannot be reached." }
        // A wallet on the phone belongs to the group, not to one of its tetnics: once for each group, from the first that answers.
        val root = e.keychainRoot.ifBlank { e.id }
        val own = if (root in groups) emptyList() else runCatching { phone(e) }.onSuccess { groups += root }.getOrElse {
            troubles[e.id] = (it as? WalletClient.Refused)?.message ?: "What is in your wallets cannot be read now. They are safe on this phone."; emptyList() }
        own + got.getOrDefault(emptyList())
    }
    val silent = mine.filter { it.keychainRoot.ifBlank { it.id } !in groups }.distinctBy { it.keychainRoot.ifBlank { it.id } }
        .flatMap { e -> runCatching { offline(e) }.getOrDefault(emptyList()) }
    return WalletsOf(silent + all, troubles)
}

/** The wallets as rows, by tetnic, with the way to a new one. */
@Composable
fun WalletRows(got: Loaded<WalletsOf>, mine: List<TetnicEntry>, open: String?, onNew: () -> Unit, courses: Map<String, List<Double>> = emptyMap(),
               amountOf: (Purse, Int) -> Pair<String, String?> = { p, d -> Fmt.amount(p.amount, d) to null }, onOpen: (Purse) -> Unit) {
    val w = got.value
    if (w == null) { Text("Reading your wallets…", color = Tet.Muted, style = Type.small); return }
    mine.forEach { e ->
        // The fullest first.
        val here = w.all.filter { it.tetnic == e.id }.sortedWith(compareByDescending<Purse> { it.mine }.thenByDescending { it.balance })
        if (here.isEmpty() && w.troubles[e.id] == null) return@forEach
        val own = here.filter { it.mine }
        Section(e.tokenLabel.ifBlank { "Tetnic" })
        w.troubles[e.id]?.let { Text(it, color = Tet.Faint, style = Type.small) }
        if (here.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth()) { val room = maxWidth; QuietCard(Modifier.fillMaxWidth(), Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            // Several wallets in one group: what they hold together stands first.
            if (own.size > 1) Column(Modifier.padding(top = 12.dp, bottom = 12.dp)) {
                Text("In your ${own.size} wallets here", color = Tet.Muted, style = Type.small)
                Text(Fmt.amount(own.sumOf { it.amount }, 4), color = Tet.Ink, style = Type.big, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            here.forEachIndexed { i, p ->
                if (i > 0 || own.size > 1) androidx.compose.material3.HorizontalDivider(thickness = 1.dp, color = Tet.Line)
                Row(Modifier.fillMaxWidth().clickable { onOpen(p) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    KeptMark(p.keptBy)
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = if (p.address == open) Tet.Green else Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(keptWords(p.keptBy, e.tokenLabel) + if (p.mine) "" else " for someone else", color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val course = courses[p.address].orEmpty()
                    if (room >= 300.dp && course.size > 1) Spark(course, p.keptBy.ink, Modifier.width(if (room < 340.dp) 48.dp else 84.dp).height(32.dp))
                    val (main, below) = if (p.known) amountOf(p, if (room < 340.dp) 2 else 4) else "–" to "not known now"
                    Column(horizontalAlignment = Alignment.End) {
                        Text(main, color = Tet.Ink, style = Type.h, maxLines = 1, softWrap = false)
                        below?.let { Text(it, color = Tet.Muted, style = Type.small, maxLines = 1, softWrap = false) }
                    }
                }
            }
        } }
    }
    SoftButton("New wallet", icon = TetIcons.Plus, small = true, onClick = onNew)
}

/** One wallet: what is in it, send, receive, and what came and went. [known] are all wallets of this person, to call them by name. */
@Composable
fun WalletPage(p: Purse, entry: TetnicEntry, known: List<Purse>, onBack: (() -> Unit)?, onPay: (String) -> Unit, onBlock: ((Long) -> Unit)? = null, onWords: (() -> Unit)? = null) =
    Page(p.name, entry.tokenLabel, onBack) {
        GlowCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KeptLine(p.keptBy, entry.tokenLabel)
            Text(if (p.known) Fmt.amount(p.amount, 9) else "–", color = Tet.Ink, style = Type.hero, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (p.known) "coins of this group" else "No tetnic of this group answers now. The wallet is safe on this phone.", color = Tet.Muted, style = Type.small)
        } }
        Row(Modifier.fillMaxWidth().widthIn(max = 420.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PadButton("Send", TetIcons.Send, Modifier.weight(1f)) { onPay("send") }
            PadButton("Receive", TetIcons.Receive, Modifier.weight(1f)) { onPay("receive") }
        }
        val h = load(p.address, p.sends, everyMs = 5000) { WalletClient(entry).history(p.address) }
        Text("What came and went", color = Tet.Ink, style = Type.h, modifier = Modifier.padding(top = 6.dp))
        val steps = h.value?.steps
        when {
            steps == null -> Text(h.error ?: "Reading the blocks…", color = if (h.error != null) Tet.Down else Tet.Muted, style = Type.small)
            steps.isEmpty() -> Text(if (h.value.complete) "Nothing yet." else "Still reading the blocks…", color = Tet.Muted, style = Type.small)
            else -> RowsCard(steps) { StepRow(it, known, onBlock) }
        }
        Text(if (p.keptBy == KeptBy.Phone) "The key is only on this phone. Whoever loses the phone needs the 24 words."
             else "${entry.tokenLabel} keeps the key and signs for you. Its administrators can use this wallet too.", color = Tet.Faint, style = Type.small)
        if (p.keptBy == KeptBy.Phone && onWords != null) SoftButton("Recovery words", small = true, onClick = onWords)
    }

@Composable
private fun StepRow(s: WalletStep, known: List<Purse>, onBlock: ((Long) -> Unit)?) {
    val came = s.change >= 0
    val other = s.others.firstOrNull()?.let { a -> known.firstOrNull { it.address == a }?.name ?: shortAddress(a) }
    Row(Modifier.fillMaxWidth().then(if (onBlock != null) Modifier.clickable { onBlock(s.epoch) } else Modifier).padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconChip(if (came) TetIcons.Receive else TetIcons.Send, if (came) Tet.Green else Tet.Muted)
        Column(Modifier.weight(1f)) {
            Text(when { other == null && came -> "Received"; other == null -> "Sent"; came -> "From $other"; else -> "To $other" } + if (s.others.size > 1) " and ${s.others.size - 1} more" else "",
                color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Block ${s.epoch}", color = Tet.Muted, style = Type.small)
        }
        Text((if (came) "+" else "−") + Fmt.amount(WalletClient.coins(kotlin.math.abs(s.change)), 9), color = if (came) Tet.Green else Tet.Ink, style = Type.h, maxLines = 1)
    }
}

/** A new wallet: first where its key shall be. [onPhone] is null while this phone cannot have one, or has one already. */
@Composable
fun NewWallet(mine: List<TetnicEntry>, onPhone: (() -> Unit)?, phoneWhy: String, onBack: () -> Unit, onMade: (Purse) -> Unit) {
    var at by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val go = rememberCoroutineScope()
    val e = mine.firstOrNull { it.id == at }
    if (e == null) Page("New wallet", "Where shall its key be?", onBack) {
        Place(KeptBy.Phone, "On this phone", if (onPhone != null) "Only you can pay with it. 24 words bring it back on another phone." else phoneWhy, onPhone != null) { onPhone?.invoke() }
        mine.forEach { t -> Place(KeptBy.Tetnic, "Kept by ${t.tokenLabel}", "It signs for you. Good for small amounts and for agents that pay.", true) { at = t.id } }
    } else {
        BackHandler { at = null }
        Page("New wallet", "Kept by ${e.tokenLabel}", { at = null }) {
            KeptLine(KeptBy.Tetnic, e.tokenLabel)
            TetField(name, "Its name, for example Daily", Modifier.widthIn(max = 420.dp)) { name = it.take(60); said = null }
            said?.let { Text(it, color = Tet.Down, style = Type.small) }
            MainButton(if (busy) "Making the key…" else "Create", enabled = name.isNotBlank() && !busy) {
                busy = true
                go.launch {
                    runCatching { withContext(Dispatchers.IO) { WalletClient(e).create(name) } }.fold(onMade) { said = (it as? WalletClient.Refused)?.message ?: "This tetnic cannot be reached." }
                    busy = false
                }
            }
        }
    }
}

@Composable
private fun Place(by: KeptBy, title: String, below: String, on: Boolean, onClick: () -> Unit) =
    QuietCard(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).then(if (on) Modifier.clickable(onClick = onClick) else Modifier)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            KeptMark(by, 52.dp)
            Column(Modifier.weight(1f)) { Text(title, color = if (on) Tet.Ink else Tet.Muted, style = Type.h); Text(below, color = Tet.Muted, style = Type.small) }
        }
    }
