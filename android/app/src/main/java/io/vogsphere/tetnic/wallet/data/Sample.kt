package io.vogsphere.tetnic.wallet.data

import io.vogsphere.tetnic.wallet.model.Balance
import io.vogsphere.tetnic.wallet.model.Book
import io.vogsphere.tetnic.wallet.model.BookLevel
import io.vogsphere.tetnic.wallet.model.Candle
import io.vogsphere.tetnic.wallet.model.ChartRange
import io.vogsphere.tetnic.wallet.model.Currency
import io.vogsphere.tetnic.wallet.model.CurrencyId
import io.vogsphere.tetnic.wallet.model.Market
import io.vogsphere.tetnic.wallet.model.Pair
import io.vogsphere.tetnic.wallet.model.Ticker
import io.vogsphere.tetnic.wallet.model.Trade
import io.vogsphere.tetnic.wallet.model.Venue
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.sin
import kotlin.random.Random

/**
 * Deterministic fake venues so screens can be built and reviewed without a chain. Two tetnic currencies on purpose
 * share the name "Tetnic" (different keychain root hashes) to keep APP-R3's disambiguation honest from day one.
 */
object Sample {
    val CUR_A = Currency(CurrencyId("7a9bd535e1c04f2a9d1187b2c3e4f5a6"), "Tetnic", "TET", 6, verified = true)
    val CUR_B = Currency(CurrencyId("b5a85120ccd2049e0f3a7b6c5d4e3f21"), "Tetnic", "TET", 6, verified = false)
    val VENUE_A = Venue("https://hal.example.ts.net", CUR_A.id, "hal exchange")
    val VENUE_B = Venue("https://zaphod.example.ts.net", CUR_B.id, "zaphod exchange")

    val directory = object : CurrencyDirectory {
        override suspend fun lookup(id: CurrencyId) = listOf(CUR_A, CUR_B).firstOrNull { it.id == id }
    }

    fun balances(): List<Balance> = listOf(
        Balance(VENUE_A, "TET", BigDecimal("12500.000000"), BigDecimal("500.000000")),
        Balance(VENUE_A, "BTC", BigDecimal("0.00042101"), BigDecimal.ZERO),
        Balance(VENUE_A, "ETH", BigDecimal("0.0315"), BigDecimal.ZERO),
        Balance(VENUE_B, "TET", BigDecimal("830.000000"), BigDecimal.ZERO),
    )

    /** Fiat value per unit for the Home total (APP-O3: display currency/price source still open). */
    val pricePhp = mapOf("BTC" to BigDecimal("3815293.27"), "ETH" to BigDecimal("181240.50"),
                         "TET@" + CUR_A.id.hash to BigDecimal("0.85"), "TET@" + CUR_B.id.hash to BigDecimal("0.12"))

    fun client(venue: Venue): VenueClient = object : VenueClient {
        override val venue = venue
        private val seed = venue.baseUrl.hashCode()
        private val pairs = listOf(
            Pair(venue, "TET/BTC", "TET", "BTC", BigDecimal("0.00000001"), BigDecimal("1")),
            Pair(venue, "TET/ETH", "TET", "ETH", BigDecimal("0.0000001"), BigDecimal("1")),
            Pair(venue, "BTC/ETH", "BTC", "ETH", BigDecimal("0.0001"), BigDecimal("0.00001")),
        )
        private fun mid(p: Pair) = when (p.symbol) { "TET/BTC" -> 0.00000022; "TET/ETH" -> 0.0000047; else -> 21.05 } *
            (if (venue == VENUE_B) 0.14 else 1.0)

        override suspend fun markets() = pairs.map { Market(it, ticker(it)) }
        override suspend fun listing() = Listing(markets(), mapOf("TET" to "Tetnic", "BTC" to "Bitcoin", "ETH" to "Ethereum"), trial = true)

        override suspend fun ticker(pair: Pair): Ticker {
            val c = series(pair, 96)
            val first = c.first().close; val last = c.last().close
            return Ticker(pair.symbol, last, first, c.maxOf { it.high }, c.minOf { it.low },
                          last * BigDecimal("0.999"), last * BigDecimal("1.001"),
                          (last - first).toDouble() / first.toDouble() * 100, 20.0, BigDecimal("120345"))
        }

        override suspend fun candles(pair: Pair, range: ChartRange) = series(pair, range.count)

        override suspend fun book(pair: Pair, depth: Int): Book {
            val m = mid(pair)
            fun lv(i: Int, s: Int) = BookLevel(bd(m * (1 + s * 0.0006 * (i + 1))), bd(500.0 + 137 * i), 1 + i % 4)
            return Book(pair.symbol, (0 until depth).map { lv(it, -1) }, (0 until depth).map { lv(it, 1) }, 12.0)
        }

        override suspend fun trades(pair: Pair, limit: Int): List<Trade> {
            val r = Random(seed + pair.symbol.hashCode())
            val now = System.currentTimeMillis()
            return (0 until limit).map { i ->
                Trade(i.toLong(), now - i * 9_000L, bd(mid(pair) * (1 + (r.nextDouble() - 0.5) * 0.004)),
                      bd(10.0 + r.nextDouble() * 900), if (r.nextBoolean()) "buy" else "sell")
            }
        }

        private fun series(pair: Pair, n: Int): List<Candle> {
            val r = Random(seed + pair.symbol.hashCode())
            val m = mid(pair); val now = System.currentTimeMillis()
            var last = m
            return (0 until n).map { i ->
                val next = m * (1 + 0.03 * sin(i / 9.0) + (r.nextDouble() - 0.5) * 0.01)
                val c = Candle(now - (n - i) * 60_000L, bd(last), bd(maxOf(last, next) * 1.002), bd(minOf(last, next) * 0.998),
                               bd(next), bd(100 + r.nextDouble() * 1000), 1 + r.nextInt(20))
                last = next; c
            }
        }
    }

    private fun bd(d: Double) = BigDecimal(d).round(java.math.MathContext(8, RoundingMode.HALF_EVEN))
}
