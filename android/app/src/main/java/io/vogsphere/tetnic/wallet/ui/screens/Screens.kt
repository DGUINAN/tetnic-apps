package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.outlined.Key
import io.vogsphere.tetnic.wallet.ui.components.Section
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.runtime.LaunchedEffect
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.wallet.Purse
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.data.AppState
import io.vogsphere.tetnic.wallet.model.Balance
import io.vogsphere.tetnic.wallet.ui.Dest
import io.vogsphere.tetnic.wallet.ui.components.CoinChip
import io.vogsphere.tetnic.wallet.ui.components.Fmt
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.TourHost
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.TokenCard
import io.vogsphere.tetnic.wallet.ui.components.coinName
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.KeyBalance
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry

/** What another page asks the wallet page to open at once: "send" or "receive". */
object WalletAsk { var what by mutableStateOf<String?>(null) }

// ---- Wallet -----------------------------------------------------------------------------------------------------------
/**
 * The wallets of this person, then the access keys of this phone as cards, then coins on exchanges. A tap opens one; on a wide
 * screen it stands beside the list. [scanned] is a wallet address that was scanned elsewhere: it opens Send at once.
 */
@Composable
fun WalletScreen(ui: AppState.Ui, keys: List<TetnicEntry>, wide: Boolean, onGo: (Dest) -> Unit, scanned: String? = null, onScanned: () -> Unit = {}, onBlock: ((TetnicEntry, Long) -> Unit)? = null) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var paying by rememberSaveable { mutableStateOf(WalletAsk.what) }
    var purse by rememberSaveable { mutableStateOf<String?>(null) }
    var making by rememberSaveable { mutableStateOf(false) }
    var again by remember { mutableStateOf(0) }
    val mine = keys.filter { it.token.isNotBlank() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val phone = remember { io.vogsphere.tetnic.wallet.ui.PhoneWallets(context) }
    var onPhone by remember { mutableStateOf(false) }
    var words by remember { mutableStateOf<Purse?>(null) }
    val got = load(mine.map { it.id + it.url }, again, everyMs = 6000) { readWallets(mine, phone::of, phone::offline) }
    // The last list stays while a new one is read, so that nothing jumps.
    var last by remember { mutableStateOf<WalletsOf?>(null) }
    // A tetnic that does not answer for a moment keeps the wallets it had: they must not vanish under a payment that is under way.
    got.value?.let { now -> last = keepWhatWasThere(last, now) }
    val all = last?.all.orEmpty()
    // What opens by itself is always this person's own: an administrator sees the wallets of other people too.
    val own = all.filter { it.mine }.maxByOrNull { it.balance }
    fun entryOf(p: Purse) = mine.firstOrNull { it.id == p.tetnic }
    val of = all.firstOrNull { it.address == purse }
    // What each of this person's wallets held, block by block, for the small curve in its row; read again only when one changes.
    val courses = load(all.filter { it.mine }.map { it.address to it.balance }) {
        all.filter { it.mine }.take(8).associate { p -> p.address to entryOf(p)?.let { e -> runCatching { io.vogsphere.tetnic.wallet.wallet.WalletClient(e).history(p.address).steps.sortedBy { it.epoch }.map { it.balance.toDouble() } }.getOrNull() }.orEmpty() }
    }.value.orEmpty()
    val ofEntry = of?.let(::entryOf)
    // Balances in the local money, the biggest first, each currency shown its own way, Bitcoin beside them.
    val fiat = remember { io.vogsphere.tetnic.wallet.wallet.Money.localFiat(context) }
    val coins = load(mine.map { it.id + it.url }, again, everyMs = 20000) { io.vogsphere.tetnic.wallet.wallet.CoinClient.readAll(mine) }.value.orEmpty()
    fun walletsOf(c: io.vogsphere.tetnic.wallet.wallet.Coin) = coins.filter { it.second.coin == c }.flatMap { it.second.wallets }
    var coinOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var makingCoin by rememberSaveable { mutableStateOf<String?>(null) }
    val groupOf = { p: Purse -> entryOf(p)?.let { e -> io.vogsphere.tetnic.wallet.wallet.Money.currencyId(e.keychainRoot) ?: e.keychainRoot.ifBlank { e.id } } ?: p.tetnic }
    val asked = (all.map(groupOf) + "BTC" + "ETH").distinct()
    val prices = load(fiat, asked, everyMs = 60000) { io.vogsphere.tetnic.wallet.wallet.Money.prices(mine, fiat, asked) }.value.orEmpty()
    var views by remember { mutableStateOf(emptyMap<String, io.vogsphere.tetnic.wallet.wallet.MoneyView>()) }
    fun viewOf(k: String) = views[k] ?: io.vogsphere.tetnic.wallet.wallet.Money.view(context, k)
    val holdings = all.filter { it.mine }.groupBy(groupOf).map { (k, ps) ->
        Holding(k, prices[k]?.name ?: ps.firstNotNullOfOrNull { entryOf(it)?.tokenLabel }?.let { "Coins of $it" } ?: "Coins", ps.fold(java.math.BigDecimal.ZERO) { a, p -> a + p.amount }, 4, prices[k])
    } + io.vogsphere.tetnic.wallet.wallet.Coin.entries.mapNotNull { c -> walletsOf(c).takeIf { it.isNotEmpty() }?.let { ws ->
        Holding(c.code, c.title, ws.fold(java.math.BigDecimal.ZERO) { a, w -> a + w.amount }, c.digits, prices[c.code]) } }
    val worthOf = { e: TetnicEntry -> all.filter { it.tetnic == e.id }.fold(java.math.BigDecimal.ZERO) { a, p -> a + (io.vogsphere.tetnic.wallet.wallet.Money.worth(p.amount, prices[groupOf(p)]) ?: p.amount) } }
    coinOpen?.let { a ->
        val hit = coins.firstNotNullOfOrNull { (e, w) -> w.wallets.firstOrNull { it.address == a }?.let { Triple(it, e, w.trial) } }
        if (hit != null) { BackHandler { coinOpen = null }; CoinWalletPage(hit.first, hit.second, hit.third, prices[hit.first.coin.code], fiat, { coinOpen = null }) { again++ }; return }
    }
    makingCoin?.let { code -> io.vogsphere.tetnic.wallet.wallet.Coin.entries.firstOrNull { it.code == code }?.let { c ->
        BackHandler { makingCoin = null }
        NewCoinWallet(c, coins.filter { it.second.coin == c && it.second.on }.map { it.first }.ifEmpty { mine }, { makingCoin = null }) { _, a -> makingCoin = null; coinOpen = a; again++ }; return } }
    LaunchedEffect(scanned) { if (scanned != null) paying = "send" }
    LaunchedEffect(WalletAsk.what) { WalletAsk.what?.let { paying = it; WalletAsk.what = null } }
    val done = { paying = null; onScanned() }

    if (paying != null && last == null)
    {
        // A page that only says "Reading your wallets…" has no way out on the screen. The phone
        // key answers slowly, and a person staring at those words has no button that means "I did not mean that".
        BackHandler { done() }
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally)
        {
            Text(got.error ?: "Reading your wallets…", color = Tet.Muted, style = Type.small, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = { done() }) { Text("Stop", color = Tet.Green, style = Type.h) }
        }
        return
    }
    // Nothing to pay from yet: make the wallet, instead of a page that only says so.
    if (paying == "send" && of == null && own == null && mine.isNotEmpty()) { done(); making = true }
    if (paying == "send") {
        BackHandler { done() }
        val se = of?.let(::entryOf) ?: own?.let(::entryOf) ?: mine.firstOrNull()
        Box(Modifier.fillMaxSize()) { TourHost("app/send", se?.url ?: "", se?.token ?: "") {
            SendScreen(of?.address ?: own?.address, all, ::entryOf, (context as? androidx.fragment.app.FragmentActivity)?.let(phone::signer), scanned, onBlock?.let { f -> { p, n -> entryOf(p)?.let { f(it, n) } } }, { again++ }) { done() }
        } }
        return
    }
    if (paying == "receive") {
        val p = of ?: own; val e = p?.let(::entryOf)
        if (p != null && e != null) { BackHandler { done() }; Box(Modifier.fillMaxSize()) { TourHost("app/receive", e.url, e.token) { ReceiveScreen(p, e) { done(); again++ } } }; return }
        paying = null; making = true
    }
    val made: (Purse) -> Unit = { making = false; onPhone = false; purse = it.address; open = null; again++ }
    words?.let { w -> BackHandler { words = null }; WordsAgain(phone, w) { words = null }; return }
    if (onPhone) { BackHandler { onPhone = false }; NewOnPhone(phone, mine, { onPhone = false }, made); return }
    if (making) { BackHandler { making = false }; NewWallet(mine, if (phone.on) ({ onPhone = true }) else null, "Only you can pay with it. Comes in one of the next versions.", { making = false }, made); return }
    val shown = mine.firstOrNull { it.id == open }
    if (!wide && shown != null) { BackHandler { open = null }; UsageScreen(shown, onBack = { open = null }); return }
    if (!wide && of != null && ofEntry != null) { BackHandler { purse = null }; WalletPage(of, ofEntry, all, { purse = null }, { paying = it }, onBlock?.let { f -> { n -> f(ofEntry, n) } }) { words = of }; return }
    val list: @Composable (Modifier) -> Unit = { room -> Column(room.verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Wallet", color = Tet.Ink, style = Type.page)
        if (mine.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().widthIn(max = 420.dp).tour("sendreceive", says = "Send, Receive"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                io.vogsphere.tetnic.wallet.ui.components.PadButton("Send", TetIcons.Send, Modifier.weight(1f)) { if (all.isEmpty()) making = true else paying = "send" }
                io.vogsphere.tetnic.wallet.ui.components.PadButton("Receive", TetIcons.Receive, Modifier.weight(1f)) { if (all.isEmpty()) making = true else paying = "receive" }
            }
            Column(Modifier.tour("overview", says = holdings.joinToString("; ") { "${it.name} ${Fmt.amount(it.units, 2)}" }.take(160))) {
                MoneyOverview(holdings, fiat, holdings.associate { it.key to viewOf(it.key) }) { k ->
                    val v = viewOf(k).next(); io.vogsphere.tetnic.wallet.wallet.Money.setView(context, k, v); views = views + (k to v) }
            }
            Column(Modifier.tour("wallets", says = all.filter { it.mine }.joinToString("; ") { it.name }.take(160))) {
                WalletRows(io.vogsphere.tetnic.wallet.ui.components.Loaded(last), mine.sortedByDescending(worthOf), if (wide) (purse ?: if (open == null) own?.address else null) else null, { making = true }, courses,
                    amountOf = { p, d -> shown(p.amount, d, prices[groupOf(p)], viewOf(groupOf(p)), fiat) }) { purse = it.address; open = null }
            }
            Column(Modifier.tour("coins", says = io.vogsphere.tetnic.wallet.wallet.Coin.entries.mapNotNull { c -> walletsOf(c).takeIf { it.isNotEmpty() }?.let { "${c.code} ${it.size}" } }.joinToString("; "))) {
                io.vogsphere.tetnic.wallet.wallet.Coin.entries.forEach { c ->
                    CoinRows(c, walletsOf(c), mine, prices[c.code], fiat, viewOf(c.code), if (coins.any { it.second.coin == c && it.second.on }) ({ makingCoin = c.code }) else null) { coinOpen = it.address }
                }
            }
            Section("Access keys")
        } else QuietCard(Modifier.fillMaxWidth()) {
            Text("No access key yet", color = Tet.Ink, style = Type.h)
            Text("A key lets this phone talk to the agents of a group. Scan the code of your tetnic and the app fetches one.", color = Tet.Muted, style = Type.small)
            Spacer(Modifier.height(14.dp))
            MainButton("Scan a code", icon = TetIcons.Scan) { onGo(Dest.Bootstrap) }
        }
        if (mine.isNotEmpty()) RowsCard(mine, Modifier.tour("keys", says = mine.joinToString("; ") { it.tokenLabel.ifBlank { "A key" } }.take(160))) { k -> KeyLine(k, ui.onKey[k.id], wide && k.id == open) { open = k.id; purse = null } }
        Column(Modifier.tour("exchange", says = ui.venues.joinToString("; ") { v -> ui.balances.filter { it.venue == v }.size.toString() + " at " + v.label }.take(160))) {
            ui.venues.forEach { v ->
                val here = ui.balances.filter { it.venue == v }
                if (here.isNotEmpty()) { Text(v.label, color = Tet.Muted, style = Type.small); RowsCard(here) { BalanceRow(it) } }
            }
        }
    } }
    val right = if (shown != null) null else (of ?: own)?.let { p -> entryOf(p)?.let { p to it } }
    val keyed = shown ?: mine.firstOrNull()
    if (wide && (right != null || keyed != null)) BoxWithConstraints(Modifier.fillMaxSize()) { val cards = (maxWidth * 0.46f).coerceIn(250.dp, 360.dp); Row(Modifier.fillMaxSize()) {
        list(Modifier.width(cards).fillMaxHeight())
        VerticalDivider(Modifier.padding(horizontal = 18.dp), 1.dp, Tet.Line)
        if (right != null) Box(Modifier.weight(1f).fillMaxHeight()) { key(right.first.address) { WalletPage(right.first, right.second, all, null, { purse = right.first.address; paying = it }, onBlock?.let { f -> { n -> f(right.second, n) } }) { words = right.first } } }
        else key(keyed!!.id) { UsageScreen(keyed, onBack = null, Modifier.weight(1f).fillMaxHeight()) }
    } } else list(Modifier.fillMaxSize())
}

/** An access key as a card. What it says about value is the tetnic's own answer, or nothing while there is none. */
private class KeyWords(val plan: String?, val caption: String, val value: String, val below: String)

/** What a key says about value: the tetnic's own answer, or nothing while there is none. */
private fun keyWords(b: KeyBalance?): KeyWords {
    val most = b?.left?.filter { it.amount.signum() > 0 }?.maxByOrNull { it.amount }
    // The plan that pays: the one the tetnic names, else one that was given to this key, else the one everybody has.
    val plan = b?.plans?.let { l -> l.firstOrNull { b.coveredBy?.contains(it.id) == true } ?: l.firstOrNull { !it.free } ?: l.firstOrNull() }
    return KeyWords(plan?.name,
        if (most != null) "Left on this key" else "Access key",
        when {
            most != null -> Fmt.amount(most.amount, 2)
            b == null -> "…"
            b.coveredBy != null -> "Covered"
            else -> "Empty"
        },
        when {
            b == null -> ""
            most != null -> coinName(most.currency) + if (b.coveredBy?.startsWith("free plan") == true) " · not used while the plan is free" else ""
            plan?.free == true -> "free" + (plan.until?.let { " until $it" } ?: "")
            b.coveredBy?.startsWith("administrators") == true -> "you are an administrator here"
            b.coveredBy != null -> b.coveredBy
            else -> "it needs value or a plan"
        })
}

/** An access key as a card: for the page of one key. */
@Composable
fun KeyCard(k: TetnicEntry, b: KeyBalance?, modifier: Modifier = Modifier) = keyWords(b).let { w ->
    TokenCard(group = k.tokenLabel, chain = k.keychainRoot, pill = w.plan?.let { "Plan: $it" }, caption = w.caption, value = w.value, below = w.below, foot = "access key", modifier = modifier)
}

/** The same key as one row of a list. */
@Composable
private fun KeyLine(k: TetnicEntry, b: KeyBalance?, here: Boolean, onClick: () -> Unit) = keyWords(b).let { w ->
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconChip(TetIcons.Key)
        Column(Modifier.weight(1f)) {
            Text(k.tokenLabel.ifBlank { "Tetnic" }, color = if (here) Tet.Green else Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(w.plan?.let { "Plan: $it" }, w.below.ifBlank { null }).joinToString(" · ").ifBlank { "access key" }, color = Tet.Muted, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(w.value, color = if (w.value == "Empty") Tet.Warn else Tet.Ink, style = Type.h, maxLines = 1)
    }
}

@Composable
private fun BalanceRow(b: Balance) =
    Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        CoinChip(b.asset.take(3), coinColor(b.asset))
        Column(Modifier.weight(1f)) {
            Text(b.asset, style = Type.h, color = Tet.Ink)
            if (b.held.signum() > 0) Text("${Fmt.amount(b.held)} in orders", color = Tet.Muted, style = Type.small)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(Fmt.amount(b.total), style = Type.h, color = Tet.Ink)
            AppState.worth(b)?.let { Text("(${Fmt.php(it)})", color = Tet.Muted, style = Type.small) }
        }
    }

// ---- Venues (exchanges the user knows; APP-R4) ----------------------------------------------------------------------------
@Composable
fun VenuesScreen(ui: AppState.Ui, state: AppState) {
    var url by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Exchanges", color = Tet.Ink, style = Type.page)
        Text("Every tetnic has its own exchange. The one you chose at the top is always here; others stay until you remove them.", color = Tet.Muted, style = Type.small)
        if (ui.venues.isNotEmpty()) RowsCard(ui.venues, Modifier.tour("list", says = ui.venues.joinToString("; ") { v -> v.label + if (v.baseUrl in ui.trial) " (trial)" else "" }.take(160))) { v ->
            Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconChip(TetIcons.Node)
                Column(Modifier.weight(1f)) {
                    Text(v.label, color = Tet.Ink, style = Type.h)
                    Text(ui.errors[v.baseUrl] ?: "${ui.markets[v.baseUrl].orEmpty().size} markets", color = if (v.baseUrl in ui.errors) Tet.Down else Tet.Muted, style = Type.small)
                }
                if (v.baseUrl in ui.trial) Pill("Trial", kind = PillKind.Warn)
                if (!ui.sample && state.isAdded(v)) SoftButton("Remove", small = true, color = Tet.Down) { state.removeVenue(v.baseUrl) }
            }
        }
        Column(Modifier.tour("add", says = if (url.isBlank()) "no address typed" else url)) {
        Text("Add an exchange", color = Tet.Ink, style = Type.h, modifier = Modifier.padding(top = 8.dp))
        TetField(url, "Address, e.g. https://host:port") { url = it }
        TetField(label, "Name (optional)") { label = it }
        MainButton("Add", enabled = url.isNotBlank()) { state.addVenue(url, label); url = ""; label = "" }
        }
    }
}
