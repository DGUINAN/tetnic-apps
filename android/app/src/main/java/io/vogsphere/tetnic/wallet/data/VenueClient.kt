package io.vogsphere.tetnic.wallet.data

import io.vogsphere.tetnic.wallet.model.Book
import io.vogsphere.tetnic.wallet.model.BookLevel
import io.vogsphere.tetnic.wallet.model.Candle
import io.vogsphere.tetnic.wallet.model.ChartRange
import io.vogsphere.tetnic.wallet.model.Market
import io.vogsphere.tetnic.wallet.model.Pair
import io.vogsphere.tetnic.wallet.model.Ticker
import io.vogsphere.tetnic.wallet.model.Trade
import io.vogsphere.tetnic.wallet.model.Venue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Market data and (later) account calls against one tetnic exchange. Screens never build URLs (ARCHITECTURE). */
interface VenueClient {
    val venue: Venue
    suspend fun markets(): List<Market>
    suspend fun ticker(pair: Pair): Ticker
    suspend fun candles(pair: Pair, range: ChartRange): List<Candle>
    suspend fun book(pair: Pair, depth: Int = 25): Book
    suspend fun trades(pair: Pair, limit: Int = 50): List<Trade>
    /** What this exchange trades, and whether it is a trial with made-up money. */
    suspend fun listing(): Listing
}

/** An exchange's own list: its markets, the names of its coins, and whether no real money moves there. */
data class Listing(val markets: List<Market>, val names: Map<String, String> = emptyMap(), val trial: Boolean = false)

class ApiError(val status: Int, message: String) : IOException(message)

/**
 * HTTP client for the exchange prototype's API (`/exchange/api/...`, the tetnic).
 * When the exchange is served as a towel (`/api/<scope>/exchange/...`), only [base] changes.
 */
class HttpVenueClient(
    override val venue: Venue,
    private val base: String = venue.baseUrl.trimEnd('/') + "/exchange/api",
    private val timeoutMs: Int = 10_000,
) : VenueClient {

    override suspend fun markets(): List<Market> = listing().markets

    override suspend fun listing(): Listing {
        val j = JSONObject(get("/markets"))
        val pairs = j.getJSONArray("pairs")
        val assets = j.optJSONArray("assets") ?: JSONArray()
        val all = (0 until assets.length()).map { assets.getJSONObject(it) }
        // A trial: the exchange moves its own prices, or none of its coins is on a chain.
        val trial = j.optBoolean("simRunning") || (all.isNotEmpty() && all.none { it.optBoolean("onChain") })
        return Listing(markets(pairs), all.associate { it.getString("code") to it.optString("name") }, trial)
    }

    private fun markets(pairs: JSONArray): List<Market> {
        return (0 until pairs.length()).map { i ->
            val p = pairs.getJSONObject(i)
            val pair = Pair(venue, p.getString("symbol"), p.getString("base"), p.getString("quote"),
                            dec(p.optString("tick"))!!, dec(p.optString("lot"))!!)
            Market(pair, p.optJSONObject("ticker")?.let(::ticker))
        }
    }

    override suspend fun ticker(pair: Pair): Ticker = ticker(JSONObject(get("/ticker", "pair" to pair.symbol)))

    override suspend fun candles(pair: Pair, range: ChartRange): List<Candle> {
        val a = JSONObject(get("/candles", "pair" to pair.symbol, "interval" to range.interval,
                               "limit" to range.count.toString())).getJSONArray("candles")
        return (0 until a.length()).map { i ->
            val c = a.getJSONArray(i)
            Candle(c.getLong(0), BigDecimal(c.getString(1)), BigDecimal(c.getString(2)), BigDecimal(c.getString(3)),
                   BigDecimal(c.getString(4)), BigDecimal(c.getString(5)), c.getInt(6))
        }
    }

    override suspend fun book(pair: Pair, depth: Int): Book {
        val j = JSONObject(get("/book", "pair" to pair.symbol, "depth" to depth.toString()))
        return Book(j.getString("pair"), levels(j.getJSONArray("bids")), levels(j.getJSONArray("asks")),
                    j.optDouble("spreadBps").takeUnless { it.isNaN() })
    }

    override suspend fun trades(pair: Pair, limit: Int): List<Trade> {
        val a = JSONArray(get("/trades", "pair" to pair.symbol, "limit" to limit.toString()))
        return (0 until a.length()).map { i ->
            val t = a.getJSONObject(i)
            Trade(t.getLong("id"), t.getLong("t"), BigDecimal(t.getString("price")), BigDecimal(t.getString("qty")),
                  t.getString("side"))
        }
    }

    // ---- wire ----------------------------------------------------------------------------------------------------
    private suspend fun get(path: String, vararg q: kotlin.Pair<String, String>): String = withContext(Dispatchers.IO) {
        val qs = q.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
        val c = URL(base + path + if (qs.isEmpty()) "" else "?$qs").openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
        c.setRequestProperty("Accept", "application/json")
        try {
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw ApiError(code, runCatching { JSONObject(body).optString("error") }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: "HTTP $code from ${venue.label}")
            body
        } finally { c.disconnect() }
    }

    companion object {
        internal fun dec(s: String?): BigDecimal? = s?.takeIf { it.isNotBlank() && it != "null" }?.let(::BigDecimal)

        internal fun ticker(t: JSONObject) = Ticker(
            pair = t.getString("pair"),
            last = dec(t.optString("last")), open = dec(t.optString("open")),
            high = dec(t.optString("high")), low = dec(t.optString("low")),
            bid = dec(t.optString("bid")), ask = dec(t.optString("ask")),
            changePct = t.optDouble("changePct").takeUnless { it.isNaN() },
            spreadBps = t.optDouble("spreadBps").takeUnless { it.isNaN() },
            volume = dec(t.optString("volume")),
        )

        internal fun levels(a: JSONArray) = (0 until a.length()).map { i ->
            val l = a.getJSONArray(i)
            BookLevel(BigDecimal(l.getString(0)), BigDecimal(l.getString(1)), l.getInt(2))
        }
    }
}
