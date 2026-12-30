package io.vogsphere.tetnic.wallet.model

import java.math.BigDecimal

/**
 * A tetnic currency is identified by its **keychain root key hash** (APP-R3), never by its name.
 * Names and symbols are looked up and may be wrong or spoofed; equality, maps and routes use this id.
 */
@JvmInline
value class CurrencyId(val hash: String) {
    init {
        require(hash.isNotBlank() && hash.all { it.isLetterOrDigit() }) { "keychain root hash must be hex/base58: $hash" }
    }
    /** Short form for the UI, always shown next to a looked-up name so two same-named currencies never look alike. */
    fun short(): String = if (hash.length <= 10) hash else hash.take(6) + "…" + hash.takeLast(4)
    override fun toString() = hash
}

/** Looked-up facts about a tetnic currency. [verified] stays false until the trust story exists (APP-O4). */
data class Currency(
    val id: CurrencyId,
    val name: String,
    val symbol: String,
    val decimals: Int,
    val verified: Boolean = false,
    /** Where this currency's own exchange lives (APP-R5), if the lookup told us. */
    val exchangeUrl: String? = null,
)

/** What a balance or a pair side can be: a tetnic currency, or a common coin every exchange supports (APP-R6). */
sealed interface Asset {
    val code: String

    data class Tetnic(val id: CurrencyId, override val code: String) : Asset
    data class Coin(override val code: String) : Asset   // "BTC", "ETH"

    companion object {
        val BTC = Coin("BTC")
        val ETH = Coin("ETH")
        val COMMON = listOf(BTC, ETH)
    }
}

/**
 * One tetnic exchange (APP-R4/R5). Every tetnic currency has its own exchange with its own books, spreads and fees;
 * books, tickers, candles and orders are always per venue and never merged.
 */
data class Venue(
    val baseUrl: String,          // e.g. https://mini.example-net.ts.net:8443 (TLS) or http://host:port in debug
    val currency: CurrencyId?,    // the tetnic currency this exchange belongs to, once known
    val label: String,
)

data class Pair(val venue: Venue, val symbol: String, val base: String, val quote: String, val tick: BigDecimal, val lot: BigDecimal)

data class Ticker(
    val pair: String,
    val last: BigDecimal?, val open: BigDecimal?, val high: BigDecimal?, val low: BigDecimal?,
    val bid: BigDecimal?, val ask: BigDecimal?,
    val changePct: Double?, val spreadBps: Double?, val volume: BigDecimal?,
)

data class Candle(val timeMs: Long, val open: BigDecimal, val high: BigDecimal, val low: BigDecimal,
                  val close: BigDecimal, val volume: BigDecimal, val trades: Int)

data class BookLevel(val price: BigDecimal, val qty: BigDecimal, val orders: Int)
data class Book(val pair: String, val bids: List<BookLevel>, val asks: List<BookLevel>, val spreadBps: Double?)

data class Trade(val id: Long, val timeMs: Long, val price: BigDecimal, val qty: BigDecimal, val takerSide: String)

data class Balance(val venue: Venue, val asset: String, val available: BigDecimal, val held: BigDecimal) {
    val total: BigDecimal get() = available + held
}

/** A market listing as one venue reports it: the pair plus its latest ticker. */
data class Market(val pair: Pair, val ticker: Ticker?)

/** Chart ranges offered everywhere (coins.ph style: 15m … 1M) mapped to a candle interval and count. */
enum class ChartRange(val label: String, val interval: String, val count: Int) {
    // the prototype exchange serves intervals 5s 15s 1m 5m 15m 1h and at most 1000 candles
    M15("15m", "5s", 180), H1("1H", "15s", 240), H4("4H", "1m", 240), D1("1D", "5m", 288),
    W1("1W", "1h", 168), MO1("1M", "1h", 720);
}
