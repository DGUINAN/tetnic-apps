package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.data.AppState
import io.vogsphere.tetnic.wallet.model.Book
import io.vogsphere.tetnic.wallet.model.Candle
import io.vogsphere.tetnic.wallet.model.ChartRange
import io.vogsphere.tetnic.wallet.model.Market
import io.vogsphere.tetnic.wallet.model.Trade
import io.vogsphere.tetnic.wallet.model.Venue
import io.vogsphere.tetnic.wallet.ui.PairRef
import io.vogsphere.tetnic.wallet.ui.components.BookRows
import io.vogsphere.tetnic.wallet.ui.components.CoinChip
import io.vogsphere.tetnic.wallet.ui.components.Fmt
import io.vogsphere.tetnic.wallet.ui.components.IconSegments
import io.vogsphere.tetnic.wallet.ui.components.PageHead
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.PriceChart
import io.vogsphere.tetnic.wallet.ui.components.Segments
import io.vogsphere.tetnic.wallet.ui.components.Spark
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.joinCandles
import io.vogsphere.tetnic.wallet.ui.components.shortNumber
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Every coin keeps its colour wherever it appears. */
fun coinColor(code: String): Color = when (code) {
    "BTC" -> Tet.chart[2]; "ETH" -> Tet.chart[3]; "USDC" -> Tet.chart[4]
    else -> listOf(Tet.chart[0], Tet.chart[1], Tet.Teal)[Math.floorMod(code.hashCode(), 3)]
}

/** What stands between the two coins differs from exchange to exchange; people see "GRK / BTC". */
fun Market.title() = "${pair.base} / ${pair.quote}"

@Composable
fun TitleRow(title: String, trial: Boolean, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val narrow = maxWidth < 270.dp
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Tet.Ink, style = Type.page, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
        if (trial) Pill(if (narrow) "Trial" else "Trial, not real money", icon = TetIcons.Info, kind = PillKind.Warn)
    }
}

/** The markets of the chosen tetnic, then those of exchanges the person added. */
@Composable
fun MarketsScreen(ui: AppState.Ui, modifier: Modifier, selected: PairRef?, onOpen: (PairRef) -> Unit) {
    var find by rememberSaveable { mutableStateOf("") }
    Column(modifier.verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TitleRow("Markets", trial = ui.venues.isNotEmpty() && ui.venues.all { it.baseUrl in ui.trial }, modifier = Modifier.tour("trial", says = if (ui.venues.isNotEmpty() && ui.venues.all { it.baseUrl in ui.trial }) "Trial, not real money" else "Real markets"))
        FindField(find, "Find a market", Modifier.tour("find", says = find.ifBlank { "no name typed" })) { find = it }
        Text("Real trading needs proofs: a trade between two currencies needs the proofs of both groups. We plan to open it in January 2027.", color = Tet.Muted, style = Type.small)
        if (ui.venues.isEmpty()) Text("Choose a tetnic at the top. Its exchange shows here.", color = Tet.Muted, style = Type.small)
        ui.venues.forEach { v ->
            if (ui.venues.size > 1) Text(v.label, color = Tet.Muted, style = Type.small, modifier = Modifier.padding(top = 6.dp))
            ui.errors[v.baseUrl]?.let { Text(it, color = Tet.Down, style = Type.small) }
            val shown = ui.markets[v.baseUrl].orEmpty().filter { matches(it, ui, find) }
            if (shown.isEmpty() && ui.errors[v.baseUrl] == null)
                Text(if (find.isBlank()) (if (ui.loading) "Reading the prices…" else "This exchange has no markets yet.") else "Nothing with that name.", color = Tet.Muted, style = Type.small)
            Column(Modifier.tour("list", says = shown.joinToString("; ") { "${it.pair.symbol} ${Fmt.amount(it.ticker?.last)}" }.take(160))) {
                shown.forEachIndexed { i, m ->
                    val here = selected == PairRef(v.baseUrl, m.pair.symbol)
                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 10.dp), 1.dp, if (here || selected == PairRef(v.baseUrl, shown[i - 1].pair.symbol)) Color.Transparent else Tet.Line)
                    MarketRow(m, ui, Modifier.clip(RoundedCornerShape(16.dp)).background(if (here) Tet.CardHi else Color.Transparent)
                        .clickable { onOpen(PairRef(v.baseUrl, m.pair.symbol)) }.padding(horizontal = 10.dp))
                }
            }
        }
    }
}

private fun matches(m: Market, ui: AppState.Ui, find: String): Boolean {
    val f = find.trim(); if (f.isEmpty()) return true
    val names = ui.names[m.pair.venue.baseUrl].orEmpty()
    return listOf(m.title(), m.pair.symbol, names[m.pair.base].orEmpty(), names[m.pair.quote].orEmpty()).any { it.contains(f, ignoreCase = true) }
}

@Composable
fun FindField(value: String, hint: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) =
    Row(modifier.fillMaxWidth().height(46.dp).background(Tet.CardHi, RoundedCornerShape(12.dp)).border(1.dp, Tet.Line, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(TetIcons.Search, null, tint = Tet.Ink, modifier = Modifier.size(19.dp))
        BasicTextField(value, onChange, Modifier.weight(1f), singleLine = true, textStyle = Type.body.copy(color = Tet.Ink), cursorBrush = SolidColor(Tet.Green),
            decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Text(hint, color = Tet.Faint, style = Type.body); field() } })
    }

/** One market in a list: coin, name, the course of the day, price and change. In a narrow list the course gives way, never the name. */
@Composable
fun MarketRow(m: Market, ui: AppState.Ui, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val room = maxWidth
    Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        val color = coinColor(m.pair.base)
        CoinChip(m.pair.base.take(3), color)
        Spacer(Modifier.width(if (room < 230.dp) 8.dp else if (room < 300.dp) 10.dp else 12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (room < 230.dp) "${m.pair.base}/${m.pair.quote}" else m.title(), color = Tet.Ink, style = Type.h, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            Text(ui.names[m.pair.venue.baseUrl]?.get(m.pair.base)?.substringBefore(" (")?.ifBlank { null } ?: m.pair.venue.label, color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (room >= 270.dp) Spark(ui.curves[AppState.curveKey(m.pair)].orEmpty(), color, Modifier.width(if (room < 300.dp) 44.dp else 56.dp).height(32.dp))
        Spacer(Modifier.width(if (room < 230.dp) 6.dp else 10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(Fmt.amount(m.ticker?.last), color = Tet.Ink, style = Type.h.copy(fontSize = Type.small.fontSize), maxLines = 1, softWrap = false)
            Text(Fmt.pct(m.ticker?.changePct), color = changeColor(m.ticker?.changePct), style = Type.small, maxLines = 1, softWrap = false)
        }
    }
}

private fun changeColor(p: Double?) = if (p == null) Tet.Muted else if (p >= 0) Tet.Up else Tet.Down

/** One market: price, course, who wants to buy and sell, the last trades. */
@Composable
fun PairScreen(ui: AppState.Ui, state: AppState, ref: PairRef, modifier: Modifier, onBack: (() -> Unit)?) {
    val venue: Venue = ui.venues.firstOrNull { it.baseUrl == ref.venueUrl } ?: return
    val market = ui.markets[venue.baseUrl]?.firstOrNull { it.pair.symbol == ref.symbol } ?: return
    var range by remember { mutableStateOf(ChartRange.M15) }
    var asLine by rememberSaveable { mutableStateOf(false) }
    var list by rememberSaveable { mutableIntStateOf(0) }
    var candles by remember(ref) { mutableStateOf<List<Candle>?>(null) }
    var book by remember(ref) { mutableStateOf<Book?>(null) }
    var trades by remember(ref) { mutableStateOf<List<Trade>>(emptyList()) }
    var silent by remember(ref) { mutableStateOf(false) }
    val pair = market.pair
    LaunchedEffect(ref, range) {
        while (true) {
            try {
                val c = state.client(venue)
                candles = joinCandles(c.candles(pair, range), 48); book = c.book(pair, 12); trades = c.trades(pair, 12); silent = false
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { silent = true }
            delay(5_000)
        }
    }
    val t = market.ticker
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PageHead(market.title(), "Exchange of ${venue.label}", onBack)
        BoxWithConstraints(Modifier.fillMaxWidth().tour("price", says = "${market.title()} ${Fmt.amount(t?.last)} ${pair.quote}, ${Fmt.pct(t?.changePct)} in 24 hours")) {
            // High, low and volume stand beside the price as in the prototype, as long as a long price and large letters leave room.
            val narrow = maxWidth / androidx.compose.ui.platform.LocalDensity.current.fontScale < 330.dp || Fmt.amount(t?.last).length > 10
            val day = listOf("High ${Fmt.amount(t?.high)}", "Low ${Fmt.amount(t?.low)}", "Vol ${t?.volume?.let { shortNumber(it.toDouble()) } ?: "—"}")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (venue.baseUrl in ui.trial) { Pill("Trial market, not real money", icon = TetIcons.Info, kind = PillKind.Warn); Spacer(Modifier.height(8.dp)) }
                    Row(verticalAlignment = Alignment.Bottom) {
                        val price = Fmt.amount(t?.last)
                        Text(price, color = Tet.Ink, style = if (price.length > 7) Type.hero.copy(fontSize = Type.hero.fontSize * (if (price.length > 8) 0.62f else 0.75f)) else Type.hero, maxLines = 1, softWrap = false)
                        Text(" ${pair.quote}", color = Tet.Muted, style = Type.h, maxLines = 1, softWrap = false, modifier = Modifier.padding(bottom = 5.dp))
                    }
                    val by = if (t?.last != null && t.open != null) (t.last - t.open).let { (if (it.signum() >= 0) "+" else "") + Fmt.amount(it) + " " } else ""
                    Text("$by(${Fmt.pct(t?.changePct)}) in 24 hours", color = changeColor(t?.changePct), style = Type.small)
                    if (narrow) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) { day.forEach { Text(it, color = Tet.Muted, style = Type.tiny.copy(fontWeight = FontWeight.Medium), maxLines = 1, softWrap = false) } }
                }
                if (!narrow) Column(horizontalAlignment = Alignment.End) { day.forEach { Text(it, color = Tet.Muted, style = Type.small) } }
            }
        }
        Row(Modifier.fillMaxWidth().tour("range", says = "Every " + RANGES[RANGES.indexOf(range)].label + ", " + if (asLine) "as a line" else "as candles"), horizontalArrangement = Arrangement.SpaceBetween) {
            Segments(RANGES.map { it.label }, RANGES.indexOf(range)) { range = RANGES[it] }
            IconSegments(listOf(TetIcons.Usage to "Line", TetIcons.Candles to "Candles"), if (asLine) 0 else 1) { asLine = it == 0 }
        }
        val read = candles
        Box(Modifier.fillMaxWidth().height(310.dp).tour("chart", says = if (read == null) (if (silent) "This exchange does not answer." else "Reading the prices…") else "${read.size} points over " + RANGES[RANGES.indexOf(range)].label), contentAlignment = Alignment.Center) {
            val c = candles
            if (c != null) PriceChart(c, asLine, Modifier.fillMaxSize())
            else Text(if (silent) "This exchange does not answer." else "Reading the prices…", color = Tet.Muted, style = Type.small)
        }
        if (silent && candles != null) Text("This exchange does not answer now. These are the last prices it gave.", color = Tet.Warn, style = Type.small)
        Row(Modifier.tour("book", says = if (list == 0) "Orders, the buy and sell side" else "Trades, the last ones"), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            listOf("Orders", "Trades").forEachIndexed { i, name ->
                Text(name, color = if (i == list) Tet.Ink else Tet.Muted, style = if (i == list) Type.h else Type.body, modifier = Modifier.clickable { list = i }.padding(vertical = 4.dp))
            }
        }
        if (list == 0) book?.let { BookRows(it, 8) } else TradeRows(trades)
    }
}

private val RANGES = listOf(ChartRange.M15, ChartRange.H1, ChartRange.D1, ChartRange.W1, ChartRange.MO1)

@Composable
private fun TradeRows(trades: List<Trade>) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
    if (trades.isEmpty()) Text("No trades yet.", color = Tet.Muted, style = Type.small)
    val clock = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    trades.forEach {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clock.format(Date(it.timeMs)), color = Tet.Muted, style = Type.small, modifier = Modifier.weight(1f))
            Text(Fmt.amount(it.price), color = if (it.takerSide.equals("buy", ignoreCase = true)) Tet.Up else Tet.Down, style = Type.small, modifier = Modifier.weight(1f))
            Text(shortNumber(it.qty.toDouble()), color = Tet.Muted, style = Type.small)
        }
    }
}
