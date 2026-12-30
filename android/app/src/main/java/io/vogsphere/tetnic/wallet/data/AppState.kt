package io.vogsphere.tetnic.wallet.data

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.vogsphere.tetnic.wallet.BuildConfig
import io.vogsphere.tetnic.wallet.model.Balance
import io.vogsphere.tetnic.wallet.model.ChartRange
import io.vogsphere.tetnic.wallet.model.Currency
import io.vogsphere.tetnic.wallet.model.CurrencyId
import io.vogsphere.tetnic.wallet.model.Market
import io.vogsphere.tetnic.wallet.model.Pair
import io.vogsphere.tetnic.wallet.model.Venue
import io.vogsphere.tetnic.wallet.wallet.KeyBalance
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.TokenUsage
import io.vogsphere.tetnic.wallet.wallet.UsageClient
import io.vogsphere.tetnic.wallet.wallet.UsageJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal

/**
 * The app's one source of state. Holds the known venues (APP-R4), their markets, the user's balances and the
 * looked-up currencies. Totals are summed across venues for Home/Wallet; books are never merged (APP-R5).
 *
 * [sample] = true shows deterministic fake venues. e2e flavor only, and only until real venues are added —
 * prod shows an empty state instead (Claude, 2026-12-15: no fake balance, no verified tick in the normal app).
 */
class AppState(app: Application) : AndroidViewModel(app) {

    data class Ui(
        val venues: List<Venue> = emptyList(),
        val markets: Map<String, List<Market>> = emptyMap(),        // venue baseUrl -> markets
        val balances: List<Balance> = emptyList(),
        val currencies: Map<CurrencyId, Currency> = emptyMap(),
        val totalPhp: BigDecimal = BigDecimal.ZERO,
        val sample: Boolean = false,
        val errors: Map<String, String> = emptyMap(),               // venue baseUrl -> last error
        val loading: Boolean = false,
        val names: Map<String, Map<String, String>> = emptyMap(),   // venue baseUrl -> coin code -> its name there
        val trial: Set<String> = emptySet(),                        // exchanges where no real money moves
        val curves: Map<String, List<Double>> = emptyMap(),         // curveKey -> the closes of the last day
        val usage: Map<String, TokenUsage> = emptyMap(),            // saved tetnic's id -> what its access key did
        val onKey: Map<String, KeyBalance> = emptyMap(),            // saved tetnic's id -> what is left on its access key
    )

    private val store = VenueStore(app)
    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    private val clients = mutableMapOf<String, VenueClient>()
    var directory: CurrencyDirectory = Sample.directory

    fun client(v: Venue): VenueClient =
        clients.getOrPut(v.baseUrl) { if (_ui.value.sample) Sample.client(v) else HttpVenueClient(v) }

    /** The exchange of the tetnic chosen at the top; every tetnic has one, nobody has to type its address. */
    private var own: Venue? = null

    fun chooseTetnic(v: Venue?) {
        if (v == own) return
        own = v; refresh()
    }

    private var running: Job? = null

    init { refresh() }

    fun refresh() {
        running?.cancel()
        running = viewModelScope.launch {
            val typed = store.all()
            val real = listOfNotNull(own) + typed.filter { it.baseUrl != own?.baseUrl }
            // Fake venues only in the e2e flavor; prod gets an empty state (Claude, 2026-12-15).
            val sample = real.isEmpty() && BuildConfig.FLAVOR == "e2e"
            val venues = if (sample) listOf(Sample.VENUE_A, Sample.VENUE_B) else real
            if (sample != _ui.value.sample) clients.clear()
            val balances = if (sample) Sample.balances() else emptyList()   // account calls come with the wallet layer
            _ui.update { it.copy(venues = venues, sample = sample, loading = true, balances = balances, totalPhp = totalPhp(balances)) }
            venues.forEach { v -> launch { read(v); curves(v) } }
            venues.mapNotNull { it.currency }.distinct().forEach { id ->
                launch { directory.lookup(id)?.let { c -> _ui.update { it.copy(currencies = it.currencies + (id to c)) } } }
            }
        }
        running?.invokeOnCompletion { e -> if (e == null) _ui.update { it.copy(loading = false) } }
    }

    /** New prices for what is on the screen; the curves of the day stay as they are. */
    suspend fun freshPrices() = coroutineScope { _ui.value.venues.forEach { v -> launch { read(v) } } }

    /** What the saved access keys did in the last 24 hours, one request for each. A tetnic that does not answer is left out. */
    suspend fun readUsage(keys: List<TetnicEntry>) = coroutineScope {
        _ui.update { u -> u.copy(usage = u.usage.filterKeys { id -> keys.any { it.id == id } }, onKey = u.onKey.filterKeys { id -> keys.any { it.id == id } }) }
        keys.filter { it.token.isNotBlank() }.forEach { k ->
            launch {
                try {
                    // Everything this person did there, also with the keys from before; an older tetnic tells only of this key.
                    val used = withContext(Dispatchers.IO) {
                        runCatching { UsageJson.sum(AdminClient(k.url, k.token, 10_000).myKeys().mapNotNull { it.use }) }.getOrNull() ?: UsageJson.parse(UsageClient(k.url, k.token, 10_000).self())
                    }
                    _ui.update { it.copy(usage = it.usage + (k.id to used)) }
                    val left = withContext(Dispatchers.IO) { KeyBalance.parse(UsageClient(k.url, k.token, 10_000).balance()) }
                    _ui.update { it.copy(onKey = it.onKey + (k.id to left)) }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { /* the page of the key says why */ }
            }
        }
    }

    private suspend fun read(v: Venue) {
        try {
            val l = client(v).listing()
            _ui.update {
                it.copy(markets = it.markets + (v.baseUrl to l.markets), names = it.names + (v.baseUrl to l.names),
                        trial = if (l.trial) it.trial + v.baseUrl else it.trial - v.baseUrl, errors = it.errors - v.baseUrl)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { _ui.update { it.copy(errors = it.errors + (v.baseUrl to "This exchange does not answer.")) } }
    }

    private suspend fun curves(v: Venue) = coroutineScope {
        _ui.value.markets[v.baseUrl].orEmpty().forEach { m ->
            launch {
                try {
                    val c = client(v).candles(m.pair, ChartRange.D1).map { it.close.toDouble() }
                    val every = maxOf(1, c.size / 24)
                    _ui.update { it.copy(curves = it.curves + (curveKey(m.pair) to c.filterIndexed { i, _ -> (c.lastIndex - i) % every == 0 })) }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { /* a row without a curve says enough */ }
            }
        }
    }

    /** Added by hand, not the exchange of the chosen tetnic. */
    fun isAdded(v: Venue) = store.all().any { it.baseUrl == v.baseUrl }

    fun addVenue(url: String, label: String) {
        store.add(Venue(url.trim().trimEnd('/'), null, label.ifBlank { url }))
        clients.clear(); refresh()
    }

    fun removeVenue(url: String) { store.remove(url); clients.clear(); refresh() }

    fun valuePhp(b: Balance): BigDecimal? = worth(b)

    companion object {
        fun curveKey(p: Pair) = p.venue.baseUrl + "|" + p.symbol

        /** Fiat value of [b] in PHP (APP-O3 open: display currency and price source). Sample prices only for now. */
        fun worth(b: Balance): BigDecimal? {
            val key = if (b.asset == "BTC" || b.asset == "ETH") b.asset else b.asset + "@" + (b.venue.currency?.hash ?: "")
            return Sample.pricePhp[key]?.let { it * b.total }
        }
    }

    private fun totalPhp(bs: List<Balance>) = bs.mapNotNull(::valuePhp).fold(BigDecimal.ZERO, BigDecimal::add)
}
