package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.data.AppState
import io.vogsphere.tetnic.wallet.model.Balance
import io.vogsphere.tetnic.wallet.ui.Dest
import io.vogsphere.tetnic.wallet.ui.PairRef
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.CoinChip
import io.vogsphere.tetnic.wallet.ui.components.DoorCard
import io.vogsphere.tetnic.wallet.ui.components.Fmt
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.GroupEmblem
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.PadButton
import io.vogsphere.tetnic.wallet.ui.components.Ring
import io.vogsphere.tetnic.wallet.ui.components.RingPart
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.shortNumber
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import io.vogsphere.tetnic.wallet.data.ChatState
import io.vogsphere.tetnic.wallet.data.chatLine
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import java.math.BigDecimal
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.SouthWest
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import io.vogsphere.tetnic.wallet.ui.components.Segments
import io.vogsphere.tetnic.wallet.ui.components.Spark
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.components.coinName
import io.vogsphere.tetnic.wallet.wallet.PlaygroundClient
import io.vogsphere.tetnic.wallet.wallet.Purse
import io.vogsphere.tetnic.wallet.wallet.WalletClient

/**
 * What the tour may tell Jag about this page. The tour asks ONE tetnic — the chosen one — and Jag keeps what he is
 * told, so a value goes only when it belongs to the tetnic being asked (Claude, 2026-12-20: with the values of the
 * whole page, "group A's Jag is told what the person owns in group B"). Everything else is sent as the step alone,
 * with no value: the label and the text are enough for a question about the page. The titles of the person's chats
 * are never sent — they are the person's own, across every group, and no tetnic needs them to explain a list.
 */
internal fun homeTourSays(asked: String?, wallets: List<Purse>, agents: List<*>?): Map<String, String> = buildMap {
    val here = wallets.filter { it.tetnic == asked }
    if (here.isNotEmpty()) put("wallets", here.joinToString("; ") { "${it.name} ${Fmt.amount(it.amount, 2)}" }.take(160))
    agents?.let { put("agents", if (it.isEmpty()) "No agent is running" else "${it.size} agents are running") }
}

/**
 * The prototype's Home. What it shows is real or not there: the ring is the coins in the wallets once there are some, with the
 * tokens of the day as its second view; before the first access key it is the way to get one.
 */
@Composable
fun HomeScreen(ui: AppState.Ui, keys: List<TetnicEntry>, wide: Boolean, size: io.vogsphere.tetnic.wallet.ui.SizeClass = if (wide) io.vogsphere.tetnic.wallet.ui.SizeClass.Medium else io.vogsphere.tetnic.wallet.ui.SizeClass.Compact, onGo: (Dest) -> Unit, onOpen: (PairRef) -> Unit, chosen: String? = null, onChoose: (String) -> Unit = {},
               chat: ChatState = viewModel()) {
    val rows = remember(ui.balances) { coinRows(ui.balances) }
    val mine = keys.filter { it.token.isNotBlank() }
    val chats by chat.ui.collectAsState()
    val walletsHere = androidx.compose.ui.platform.LocalContext.current.let { c -> remember { io.vogsphere.tetnic.wallet.ui.PhoneWallets(c) } }
    val wallets = load(mine.map { it.id + it.url }, everyMs = 10_000) { readWallets(mine, walletsHere::of, walletsHere::offline) }.value?.all.orEmpty()
    // Coins of two groups are never added up: the ring is the group of the chosen tetnic, or else the one with the fullest wallet.
    val own = remember(wallets) { wallets.filter { it.mine }.sortedByDescending { it.balance } }
    val ringed = remember(own, chosen) {
        val lead = own.firstOrNull { it.tetnic == chosen } ?: own.firstOrNull()
        own.filter { lead != null && sameChain(it.address, lead.address) }
    }
    val group = mine.firstOrNull { it.id == ringed.firstOrNull()?.tetnic }?.tokenLabel.orEmpty()
    fun colorOf(p: Purse): Color = ringed.indexOf(p).let { if (it < 0) Tet.Faint else Tet.chart[minOf(it, 4)] }
    val listed = (ringed + own.filter { it !in ringed }).take(if (wide) 5 else 3)
    // What each wallet held, block by block; read again only when one of them changes.
    val courses = load(listed.map { it.address to it.balance }) {
        listed.associate { p -> p.address to mine.firstOrNull { it.id == p.tetnic }?.let { e -> runCatching { WalletClient(e).history(p.address).steps.sortedBy { it.epoch }.map { it.balance.toDouble() } }.getOrNull() }.orEmpty() }
    }.value.orEmpty()
    val sel = mine.firstOrNull { it.id == chosen } ?: mine.firstOrNull()
    // The concept's third button: load the chosen key from a wallet, without a way through other pages.
    var loading by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (loading && sel != null) {
        androidx.activity.compose.BackHandler { loading = false }
        LoadKeyScreen(sel, "your access key", twoColumns = io.vogsphere.tetnic.wallet.ui.loadInTwoColumns(size)) { loading = false }
        return
    }
    // A tablet: the engine stands with the wallets on the right.
    val engineRight = io.vogsphere.tetnic.wallet.ui.engineBesideWallets(size)
    val agents = load(sel?.id) { sel?.let { PlaygroundClient(it.url, it.token).list() }.orEmpty() }.value?.filter { it.state != "TERMINATED" }
    // Only what belongs to the tetnic being asked; see homeTourSays.
    val homeSays = remember(chosen, wallets, agents) { homeTourSays(chosen, wallets, agents) }

    @Composable
    fun first() {
        val full = ringed.filter { it.balance > 0 }
        val parts = full.take(4).mapIndexed { i, w -> RingPart(w.name, w.amount, Tet.chart[i]) } +
            (if (full.size > 4) listOf(RingPart("others", WalletClient.coins(full.drop(4).sumOf { it.balance }), Tet.chart[4])) else emptyList())
        io.vogsphere.tetnic.wallet.ui.components.GroupBanner(keys.firstOrNull { it.id == chosen })
        Hero(ui, rows, mine, parts, WalletClient.coins(full.sumOf { it.balance }), group, waiting = mine.isEmpty() && keys.any { !it.isAnchor }, onGo)
        if (mine.isNotEmpty()) Row(Modifier.fillMaxWidth().tour("actions", says = "Receive, Send, Load key, Scan"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PadButton("Receive", TetIcons.Receive, Modifier.weight(1f)) { WalletAsk.what = "receive"; onGo(Dest.Wallet) }
            PadButton("Send", TetIcons.Send, Modifier.weight(1f)) { WalletAsk.what = "send"; onGo(Dest.Wallet) }
            PadButton("Load key", TetIcons.Key, Modifier.weight(1f)) { loading = true }
            PadButton("Scan", TetIcons.Scan, Modifier.weight(1f)) { onGo(Dest.Bootstrap) }
        }
    }

    /** The wallets, fullest first, each with its course where the group told one; a tap leads to all of them. */
    @Composable
    fun money() {
        if (listed.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth()) {
            val room = maxWidth
            RowsCard(listed, Modifier.tour("wallets", says = homeSays["wallets"])) { p ->
                Row(Modifier.fillMaxWidth().clickable { onGo(Dest.Wallet) }.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    KeptMark(p.keptBy, 42.dp)
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(keptWords(p.keptBy, mine.firstOrNull { it.id == p.tetnic }?.tokenLabel.orEmpty()), color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val course = courses[p.address].orEmpty()
                    if (room >= 300.dp && course.size > 1) Spark(course, colorOf(p), Modifier.width(if (room < 340.dp) 48.dp else 84.dp).height(32.dp))
                    Text(if (p.known) Fmt.amount(p.amount, 2) else "–", color = Tet.Ink, style = Type.h, maxLines = 1, softWrap = false)
                }
            }
        }
        if (rows.isNotEmpty()) RowsCard(rows) { CoinRow(it) }
    }

    /** The access keys and the agents: one row each, the page behind it has the rest. */
    @Composable
    fun doors() {
        if (mine.isEmpty()) return
        val used = mine.sumOf { used(ui, it) }
        val left = mine.singleOrNull()?.let { ui.onKey[it.id] }?.left?.filter { it.amount.signum() > 0 }?.maxByOrNull { it.amount }
        if (!engineRight) sel?.let { EngineCard(it, Modifier.tour("engine")) }
        // The same 24 hours as the sentence, hour by hour, over all keys: tokens read and written.
        val perHour = tokensPerHour(mine.mapNotNull { ui.usage[it.id] }.map { it.tokensIn to it.tokensOut })
        val keysTitle = if (mine.size == 1) "1 access key" else "${mine.size} access keys"
        val keysBelow = left?.let { "${Fmt.amount(it.amount, 2)} ${coinName(it.currency)} to use" }
            ?: if (used > 0) "${shortNumber(used.toDouble())} tokens in 24 hours" else "Not used in the last 24 hours"
        DoorCard(TetIcons.Key, keysTitle, keysBelow, Modifier.tour("keys"),
                 right = if (perHour.any { it > 0 }) ({ io.vogsphere.tetnic.wallet.ui.components.Spark(perHour, Tet.chart[0]) }) else null) { onGo(Dest.Wallet) }
        val agentsTitle = when { agents == null -> "Agents"; agents.isEmpty() -> "No agent is running"; agents.size == 1 -> "1 agent is running"; else -> "${agents.size} agents are running" }
        val agentsBelow = if (agents.isNullOrEmpty()) "An agent works on when you close the app"
            else agents.take(3).joinToString(", ") { it.name.ifBlank { it.model } } + if (agents.size > 3) " and more" else ""
        DoorCard(TetIcons.Play, agentsTitle, agentsBelow, Modifier.tour("agents", says = homeSays["agents"])) { onGo(Dest.Playground) }
    }

    @Composable
    fun markets() {
        val shown = ui.venues.firstOrNull() ?: return
        val some = ui.markets[shown.baseUrl].orEmpty().take(if (wide) 6 else 3)
        if (some.isEmpty()) return
        TitleRow("Markets", trial = shown.baseUrl in ui.trial, modifier = Modifier.padding(top = 6.dp))
        RowsCard(some, Modifier.tour("markets", says = "${some.size} pairs${if (shown.baseUrl in ui.trial) ", trial" else ""} at ${shown.label}")) { MarketRow(it, ui, Modifier.clickable { onOpen(PairRef(shown.baseUrl, it.pair.symbol)) }) }
    }

    /** The newest chats; a tap goes on where it stopped. */
    @Composable
    fun lastChats(n: Int) {
        val last = chats.conversations.sortedByDescending { it.createdAt }.take(n)
        if (last.isEmpty()) return
        Text("Last chats", color = Tet.Ink, style = Type.head, modifier = Modifier.padding(top = 6.dp))
        RowsCard(last, Modifier.tour("chats")) { c ->
            Column(Modifier.fillMaxWidth().clickable { chat.selectConversation(c.id); onGo(Dest.Chat) }.padding(vertical = 12.dp)) {
                Text(c.title.ifBlank { "Untitled" }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(chatLine(c, System.currentTimeMillis()), color = Tet.Muted, style = Type.small, maxLines = 1)
            }
        }
    }

    /** Unfolded only: every group this phone has a key for, and what the key did today; a tap makes it the one the app works with. */
    @Composable
    fun groups() {
        if (mine.size < 2) return
        Text("My tetnics", color = Tet.Ink, style = Type.head, modifier = Modifier.padding(top = 6.dp))
        RowsCard(mine) { k ->
            Row(Modifier.fillMaxWidth().clickable { onChoose(k.id) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                GroupEmblem(Modifier.size(36.dp))
                Column(Modifier.weight(1f)) {
                    Text(k.tokenLabel.ifBlank { "Tetnic" }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val n = used(ui, k)
                    Text(if (n > 0) "${shortNumber(n.toDouble())} tokens in 24 hours" else "not used in 24 hours", color = Tet.Muted, style = Type.small, maxLines = 1)
                }
                if (k.id == chosen) Pill("Chosen", kind = PillKind.Ok)
            }
        }
    }

    // Unfolded (c3): the ring, what to do and the doors on the left; everything that is a list on the right, the wider side.
    if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { first(); HomeNeeds(ui, mine, sel, onChoose, onGo); doors(); lastChats(3) }
        Column(Modifier.weight(1.2f).verticalScroll(rememberScrollState()).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { money(); if (engineRight) sel?.let { EngineCard(it, Modifier.tour("engine")) }; markets(); groups() }
    } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        first(); HomeNeeds(ui, mine, sel, onChoose, onGo); money(); doors(); markets(); lastChats(2)
    }
}

/** Tokens read and written by several keys, added up hour by hour; the lists end at the newest hour. */
fun tokensPerHour(keys: List<Pair<List<Long>, List<Long>>>): List<Double> {
    val n = keys.maxOfOrNull { maxOf(it.first.size, it.second.size) } ?: return emptyList()
    fun at(l: List<Long>, i: Int) = l.getOrNull(l.size - n + i) ?: 0L
    return (0 until n).map { i -> keys.sumOf { at(it.first, i) + at(it.second, i) }.toDouble() }
}

private fun used(ui: AppState.Ui, k: TetnicEntry): Long = ui.usage[k.id]?.let { it.tokensIn.sum() + it.tokensOut.sum() } ?: 0L

/** The number in the middle of the ring: as large as its length allows, so that it stays inside at a large font too. */
@Composable
private fun RingNumber(text: String) =
    Text(text, color = Tet.Ink, maxLines = 1, softWrap = false, style = when { text.length <= 6 -> Type.big.copy(fontSize = Type.hero.fontSize * 0.72f); text.length <= 8 -> Type.big; else -> Type.page })

/** The ring. [coins] are the wallets of one group and [total] what is in them; a tap on the ring or the switch below shows the tokens of the day. */
@Composable
private fun Hero(ui: AppState.Ui, rows: List<CoinRowData>, mine: List<TetnicEntry>, coins: List<RingPart>, total: BigDecimal, group: String, waiting: Boolean, onGo: (Dest) -> Unit) {
    val byKey = mine.map { it to used(ui, it) }.filter { it.second > 0 }.sortedByDescending { it.second }
    val views = listOfNotNull("Coins".takeIf { coins.isNotEmpty() || rows.isNotEmpty() }, "Tokens".takeIf { byKey.isNotEmpty() })
    var view by rememberSaveable { mutableIntStateOf(0) }
    val turn = Modifier.clip(CircleShape).clickable(enabled = views.size > 1, onClickLabel = "Show the other view") { view = (view + 1) % views.size }
    // Jag reads the page through this: what the ring shows right now, in words.
    val showing = when (views.getOrNull(view.coerceAtMost(views.lastIndex))) {
        "Coins" -> if (coins.isNotEmpty()) "In my wallets: ${Fmt.amount(total, 2)}${if (group.isBlank()) "" else " coins of $group"}"
                   else "On exchanges: ${Fmt.php(ui.totalPhp)}"
        "Tokens" -> "Used in 24 hours: ${shortNumber(byKey.sumOf { it.second }.toDouble())} tokens"
        else -> "Nothing to show yet"
    }
    GlowCard(Modifier.fillMaxWidth().tour("ring", says = showing)) {
        Column(Modifier.fillMaxWidth().padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when (views.getOrNull(view.coerceAtMost(views.lastIndex))) {
                "Coins" -> Box(turn) {
                    if (coins.isNotEmpty()) Ring(coins) {
                        Text(if (coins.size == 1) "In my wallet" else "In my wallets", color = Tet.Muted, style = Type.small)
                        RingNumber(if (total >= BigDecimal(1_000_000)) shortNumber(total.toDouble()) else Fmt.amount(total, 2))
                        Text(if (group.isBlank()) "coins" else "coins of $group", color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(140.dp), textAlign = TextAlign.Center)
                    } else Ring(rows.map { RingPart(it.asset, it.php, it.color) }) {
                        Text("On exchanges", color = Tet.Muted, style = Type.small)
                        RingNumber(Fmt.php(ui.totalPhp))
                        if (ui.sample) Text("made-up numbers", color = Tet.Warn, style = Type.small)
                    }
                }
                "Tokens" -> {
                    // With one key the ring shows read and written; with more it shows which group the work was for.
                    val parts = if (byKey.size > 1) byKey.take(5).mapIndexed { i, (k, n) -> RingPart(k.tokenLabel, BigDecimal(n), Tet.chart[i]) }
                                else ui.usage.getValue(byKey[0].first.id).let { listOf(RingPart("read", BigDecimal(it.tokensIn.sum()), Tet.chart[0]), RingPart("written", BigDecimal(it.tokensOut.sum()), Tet.chart[1])) }
                    Box(turn) { Ring(parts) {
                        Text("Used in 24 hours", color = Tet.Muted, style = Type.small)
                        RingNumber(shortNumber(byKey.sumOf { it.second }.toDouble()))
                        Text("tokens", color = Tet.Muted, style = Type.small)
                    } }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        parts.filter { it.value.signum() > 0 }.forEach {
                            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                Box(Modifier.size(9.dp).background(it.color, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
                                Text(it.label, color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                else -> {
                    Spacer(Modifier.height(8.dp))
                    GroupEmblem(Modifier.size(112.dp))
                    Spacer(Modifier.height(14.dp))
                    Text(if (waiting) "Almost connected" else if (mine.isEmpty()) "Connect your group" else "Connected", color = Tet.Ink, style = Type.big, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(6.dp))
                    Text(if (waiting) "This phone knows the tetnic, only its access key is missing."
                         else if (mine.isEmpty()) "Scan the code of your tetnic once. The app fetches its own access key."
                         else "Nothing was used in the last 24 hours. Ask one of the agents something.",
                         color = Tet.Muted, style = Type.small, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp))
                    Spacer(Modifier.height(16.dp))
                    if (waiting) MainButton("Get the access key", icon = TetIcons.Key) { onGo(Dest.Tetnics) }
                    else if (mine.isEmpty()) MainButton("Scan a code", icon = TetIcons.Scan) { onGo(Dest.Bootstrap) }
                    else MainButton("Open the chat") { onGo(Dest.Chat) }
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (views.size > 1) { Spacer(Modifier.height(12.dp)); Segments(views, view.coerceAtMost(views.lastIndex)) { view = it } }
        }
    }
}

/** One coin of the wallet. */
@Composable
private fun CoinRow(row: CoinRowData) =
    Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        CoinChip(row.asset.take(3), row.color)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.asset, color = Tet.Ink, style = Type.h)
            Text(row.subtitle, color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(Fmt.amount(row.qty), color = Tet.Ink, style = Type.h)
            Text("(${Fmt.php(row.php)})", color = Tet.Muted, style = Type.small)
        }
    }

private data class CoinRowData(val asset: String, val qty: BigDecimal, val php: BigDecimal, val subtitle: String, val color: androidx.compose.ui.graphics.Color)

/** The wallet by coin, what is worth the most first; a chart has five colours, so at most five. */
private fun coinRows(balances: List<Balance>): List<CoinRowData> =
    balances.groupBy { it.asset }.map { (asset, bs) ->
        CoinRowData(asset, bs.fold(BigDecimal.ZERO) { a, b -> a + b.total }, bs.fold(BigDecimal.ZERO) { a, b -> a + (AppState.worth(b) ?: BigDecimal.ZERO) },
                    bs.map { it.venue.label }.distinct().joinToString(" · "), Tet.chart[0])
    }.sortedByDescending { it.php }.take(5).mapIndexed { i, r -> r.copy(color = Tet.chart[i]) }
