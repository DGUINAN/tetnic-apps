package io.vogsphere.tetnic.wallet.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.vogsphere.tetnic.wallet.ui.components.Fmt
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.Section
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.mix
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.Coin
import io.vogsphere.tetnic.wallet.wallet.CoinClient
import io.vogsphere.tetnic.wallet.wallet.CoinPurse
import io.vogsphere.tetnic.wallet.wallet.CoinSent
import io.vogsphere.tetnic.wallet.wallet.CoinTrial
import io.vogsphere.tetnic.wallet.wallet.Money
import io.vogsphere.tetnic.wallet.wallet.MoneyView
import io.vogsphere.tetnic.wallet.wallet.Price
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.WalletClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal

/*
 * All of a person's money in one list, the most valuable first, in their own money, and the Bitcoin wallets
 * their keys have on their tetnics. Each currency is shown its own way: tap it to switch between its units, the local money, or
 * both; the phone remembers the choice for that currency.
 */

/** One currency this person holds: [key] names it for its price and its view (a currency id, or "BTC"). */
data class Holding(val key: String, val name: String, val units: BigDecimal, val digits: Int, val price: Price?) {
    val worth: BigDecimal? get() = Money.worth(units, price)
}

/** The biggest first by local value; those without a price after, by name. */
fun byValue(all: List<Holding>): List<Holding> =
    all.sortedWith(compareByDescending<Holding> { it.worth != null }.thenByDescending { it.worth ?: BigDecimal.ZERO }.thenBy { it.name })

/** An amount the way this currency is shown: the main text and, for "both", the second line. */
fun shown(units: BigDecimal, digits: Int, price: Price?, view: MoneyView, fiat: String): Pair<String, String?> {
    val local = Money.worth(units, price)
    return when {
        local == null || view == MoneyView.Units -> Fmt.amount(units, digits) to null
        view == MoneyView.Local -> Money.local(local, fiat) to null
        else -> Fmt.amount(units, digits) to "≈ " + Money.local(local, fiat)
    }
}

/** The top of the wallet page: what everything is worth together, then each currency, the biggest first. */
@Composable
fun MoneyOverview(all: List<Holding>, fiat: String, views: Map<String, MoneyView>, onView: (String) -> Unit) {
    if (all.isEmpty()) return
    val sorted = byValue(all)
    val total = sorted.mapNotNull { it.worth }.fold(BigDecimal.ZERO, BigDecimal::add)
    GlowCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("All your money", color = Tet.Muted, style = Type.small)
        Text(Money.local(total, fiat), color = Tet.Ink, style = Type.hero, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sorted.any { it.worth == null }) Text("Without what has no price yet", color = Tet.Faint, style = Type.small)
        sorted.forEach { h ->
            HorizontalDivider(Modifier.padding(top = 8.dp), thickness = 1.dp, color = Tet.Line)
            val view = views[h.key] ?: MoneyView.Both
            Row(Modifier.fillMaxWidth().clickable { onView(h.key) }.padding(top = 8.dp)
                .semantics { contentDescription = "${h.name}, shown as ${view.name.lowercase()}; tap to change" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CurrencyMark(h.key, 34.dp)
                Column(Modifier.weight(1f)) {
                    Text(h.name, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(priceLine(h.price, fiat), color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val (main, below) = shown(h.units, h.digits, h.price, view, fiat)
                Column(horizontalAlignment = Alignment.End) {
                    Text(main, color = Tet.Ink, style = Type.h, maxLines = 1, softWrap = false)
                    below?.let { Text(it, color = Tet.Muted, style = Type.small, maxLines = 1, softWrap = false) }
                }
            }
        }
        Text("Tap a currency to show it in its units, in ${fiat}, or both.", color = Tet.Faint, style = Type.small, modifier = Modifier.padding(top = 8.dp))
    } }
}

/** What one unit is worth, and where that comes from, in plain words. */
fun priceLine(p: Price?, fiat: String): String = when {
    p == null -> "No price yet"
    p.value == null -> p.reason?.let { "No price: $it" } ?: "No price yet"
    p.source == "default" -> "1 = " + Money.local(p.value, fiat) + " (set price until the market settles)" +
        (p.traded?.let { " · last trade " + Money.local(it, fiat) } ?: "")
    else -> "1 = " + Money.local(p.value, fiat)
}

/** Bitcoin's mark, or the group's ring for a tetnic currency. */
@Composable
fun CurrencyMark(key: String, size: Dp = 42.dp) = when (key) {
    "BTC" -> CoinLetter("₿", Color(0xFFF7931A), size)
    "ETH" -> CoinLetter("Ξ", Color(0xFF8A92B2), size)
    else -> KeptMark(io.vogsphere.tetnic.wallet.wallet.KeptBy.Tetnic, size)
}

@Composable
private fun CoinLetter(letter: String, ink: Color, size: Dp) =
    Box(Modifier.size(size).background(mix(ink, Tet.Card, 0.22f), RoundedCornerShape(size * 0.31f)), contentAlignment = Alignment.Center) {
        Text(letter, color = mix(ink, Tet.Ink, 0.25f), fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.Bold)
    }

/** The wallets of one coin, the fullest first, and the way to a new one. */
@Composable
fun CoinRows(coin: Coin, all: List<CoinPurse>, mine: List<TetnicEntry>, price: Price?, fiat: String, view: MoneyView, onNew: (() -> Unit)?, onOpen: (CoinPurse) -> Unit) {
    if (all.isEmpty() && onNew == null) return
    Section(coin.title)
    if (all.isNotEmpty()) QuietCard(Modifier.fillMaxWidth(), Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        all.sortedByDescending { it.amount + it.pending }.forEachIndexed { i, b ->
            if (i > 0) HorizontalDivider(thickness = 1.dp, color = Tet.Line)
            Row(Modifier.fillMaxWidth().clickable { onOpen(b) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CurrencyMark(coin.code)
                Column(Modifier.weight(1f)) {
                    Text(b.name, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(b.trouble ?: ("Kept by " + (mine.firstOrNull { it.id == b.tetnic }?.tokenLabel ?: "a tetnic") +
                        if (b.pending.signum() != 0) " · " + Fmt.amount(b.pending, coin.digits) + " on its way" else ""),
                        color = if (b.trouble != null) Tet.Down else Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val (main, below) = shown(b.amount, coin.digits, price, view, fiat)
                Column(horizontalAlignment = Alignment.End) {
                    Text(main, color = Tet.Ink, style = Type.h, maxLines = 1, softWrap = false)
                    below?.let { Text(it, color = Tet.Muted, style = Type.small, maxLines = 1, softWrap = false) }
                }
            }
        }
    }
    if (onNew != null) SoftButton("New ${coin.title} wallet", icon = TetIcons.Plus, small = true, onClick = onNew)
}

/** Said before the first coin comes in: where the key is, and what that means when the tetnic is gone. */
@Composable
private fun KeyIsWithTheTetnic(coin: Coin) = Text("The tetnic keeps the key of this wallet, not this phone. If the tetnic is lost without a backup, " +
    "its ${coin.title} is lost too. Start with small amounts.", color = Tet.Ink, style = Type.small)

/** A new wallet of [coin], kept by one of the tetnics this phone has a key for. */
@Composable
fun NewCoinWallet(coin: Coin, mine: List<TetnicEntry>, onBack: () -> Unit, onMade: (TetnicEntry, String) -> Unit) {
    var at by rememberSaveable { mutableStateOf(mine.singleOrNull()?.id) }
    var name by rememberSaveable { mutableStateOf(coin.title) }
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val go = rememberCoroutineScope()
    Page("New ${coin.title} wallet", "A tetnic keeps its key and signs for you", onBack) {
        if (mine.size > 1) mine.forEach { t ->
            QuietCard(Modifier.fillMaxWidth().clickable { at = t.id }) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    KeptMark(io.vogsphere.tetnic.wallet.wallet.KeptBy.Tetnic, 40.dp)
                    Text("Kept by ${t.tokenLabel}", color = if (t.id == at) Tet.Green else Tet.Ink, style = Type.h, modifier = Modifier.weight(1f))
                }
            }
        }
        TetField(name, "Its name", Modifier.widthIn(max = 420.dp)) { name = it.take(60); said = null }
        KeyIsWithTheTetnic(coin)
        Text("${coin.title} is in a trial: each send is limited (100 dollars by default). Receiving has no limit. We plan to open this for all amounts in January 2027, in groups that have their proofs.", color = Tet.Muted, style = Type.small)
        said?.let { Text(it, color = Tet.Down, style = Type.small) }
        val e = mine.firstOrNull { it.id == at }
        MainButton(if (busy) "Making the key…" else "Create", enabled = e != null && name.isNotBlank() && !busy) {
            busy = true
            go.launch {
                runCatching { withContext(Dispatchers.IO) { CoinClient(e!!, coin).create(name) } }
                    .fold({ onMade(e!!, it) }) { said = it.message ?: "This tetnic cannot be reached." }
                busy = false
            }
        }
    }
}

/** One Bitcoin or Ether wallet: what is in it, its address to receive, and a send. */
@Composable
fun CoinWalletPage(b: CoinPurse, entry: TetnicEntry, trial: CoinTrial?, price: Price?, fiat: String, onBack: (() -> Unit)?, onChanged: () -> Unit) {
    val coin = b.coin
    val context = LocalContext.current
    val go = rememberCoroutineScope()
    var to by rememberSaveable(b.address) { mutableStateOf("") }
    var amount by rememberSaveable(b.address) { mutableStateOf("") }
    var all by rememberSaveable(b.address) { mutableStateOf(false) }
    var speed by rememberSaveable(b.address) { mutableStateOf("normal") }
    var checking by rememberSaveable(b.address) { mutableStateOf(false) }
    var id by rememberSaveable(b.address) { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf<CoinSent?>(null) }
    Page(b.name, "${coin.title} · kept by ${entry.tokenLabel}", onBack) {
        GlowCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { CurrencyMark(coin.code, 28.dp); Text(coin.title, color = Tet.Muted, style = Type.small) }
            Text(Fmt.amount(b.amount, coin.digits) + " " + coin.code, color = Tet.Ink, style = Type.hero, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Money.worth(b.amount, price)?.let { Text("≈ " + Money.local(it, fiat), color = Tet.Muted, style = Type.h) }
            if (b.pending.signum() != 0) Text(Fmt.amount(b.pending, coin.digits) + " ${coin.code} on its way, not confirmed yet", color = Tet.Muted, style = Type.small)
        } }

        Section("Receive")
        QuietCard(Modifier.fillMaxWidth()) { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            QrPicture(coin.qr(b.address), Modifier.widthIn(max = 240.dp).fillMaxWidth())
            Text(b.address, color = Tet.Ink, style = Type.mono, textAlign = TextAlign.Center)
            Text("Only ${coin.title} can come to this address. Coins of a tetnic group cannot." +
                if (coin == Coin.ETH) " Send only on Ethereum itself, not on another network." else "", color = Tet.Muted, style = Type.small, textAlign = TextAlign.Center)
            SoftButton("Copy", icon = TetIcons.Copy, small = true) {
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("${coin.title} address", b.address))
            }
            if (b.amount.signum() == 0) KeyIsWithTheTetnic(coin)
        } }

        Section("Send")
        val s = sent
        if (s != null) GlowCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (s.already) "This was sent before" else "Sent", color = Tet.Green, style = Type.h)
            Text(Fmt.amount(s.amount, coin.digits) + " ${coin.code}" + (s.fee?.let { (if (coin == Coin.ETH) ", fee at most " else ", fee ") + Fmt.amount(it, coin.decimals) + " ${coin.code}" } ?: ""), color = Tet.Ink, style = Type.small)
            Text(s.id, color = Tet.Ink, style = Type.mono)
            s.note?.let { Text(it, color = Tet.Muted, style = Type.small) }
            Text(if (coin == Coin.BTC) "It counts once a block has it, usually within an hour." else "It counts once a block has it, usually within a minute.", color = Tet.Muted, style = Type.small)
            SoftButton("Send again", small = true) { sent = null; to = ""; amount = ""; all = false; checking = false; id = java.util.UUID.randomUUID().toString() }
        } }
        else if (trial?.maySend == false) Text("During the trial only the keys the administrator named may send ${coin.title} from this tetnic.", color = Tet.Muted, style = Type.small)
        else QuietCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TetField(to, coin.hint, Modifier.fillMaxWidth()) { to = it.trim(); checking = false; said = null }
            if (!all) TetField(amount, "Amount in ${coin.code}, for example " + (if (coin == Coin.BTC) "0.0005" else "0.01"), Modifier.fillMaxWidth()) { amount = it; checking = false; said = null }
            val minor = if (all) null else coin.minor(amount)
            minor?.let { v -> Money.worth(coin.units(v), price)?.let { Text("≈ " + Money.local(it, fiat), color = Tet.Muted, style = Type.small) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (if (coin == Coin.BTC) listOf("slow" to "Slow", "normal" to "Normal", "fast" to "Fast") else listOf("normal" to "Normal", "fast" to "Fast")).forEach { (k, w) ->
                    SoftButton(w, small = true, color = if (speed == k) Tet.Green else Tet.Ink) { speed = k; checking = false }
                }
            }
            SoftButton(if (all) "Send everything ✓" else "Send everything", small = true, color = if (all) Tet.Green else Tet.Ink) { all = !all; checking = false }
            trial?.why?.let { Text(it.replaceFirstChar { c -> c.uppercase() } + ".", color = Tet.Faint, style = Type.small) }
            said?.let { Text(it, color = Tet.Down, style = Type.small) }
            val ready = to.length >= 14 && (all || minor != null) && !busy
            if (!checking) MainButton("Check", enabled = ready) { checking = true }
            else {
                Text("Send " + (if (all) "everything in this wallet" else Fmt.amount(coin.units(minor!!), coin.decimals) + " ${coin.code}") + " to\n" + to +
                    "\nA ${coin.title} payment cannot be taken back.", color = Tet.Ink, style = Type.small)
                MainButton(if (busy) "Sending…" else "Send now", enabled = ready) {
                    busy = true; said = null
                    go.launch {
                        runCatching { withContext(Dispatchers.IO) { CoinClient(entry, coin).send(b.address, to, minor, speed, id) } }
                            .fold({ sent = it; onChanged() }) { said = it.message ?: "This tetnic cannot be reached." }
                        busy = false
                    }
                }
            }
        } }

        Text("${entry.tokenLabel} keeps this wallet's key and signs for you. The key does not leave the tetnic.", color = Tet.Faint, style = Type.small)
    }
}
