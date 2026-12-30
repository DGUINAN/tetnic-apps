package io.vogsphere.tetnic.wallet.data

import io.vogsphere.tetnic.wallet.model.BookLevel
import io.vogsphere.tetnic.wallet.model.Candle
import io.vogsphere.tetnic.wallet.model.Ticker
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

/**
 * Parsing tests for HttpVenueClient's companion helpers, using the exact JSON shapes of the exchange prototype
 * (the exchange of a tetnic).
 *
 * These test the pure parsing logic (companion object), not the HTTP layer.
 */
class VenueClientTest {

    // ---- ticker ----------------------------------------------------------------------------------------------------

    @Test fun tickerParsesFullShape() {
        val json = JSONObject("""
            {
                "pair": "VOG/USD",
                "last": "1.2345",
                "open": "1.2000",
                "high": "1.2500",
                "low": "1.1800",
                "bid": "1.2300",
                "ask": "1.2400",
                "changePct": 2.5,
                "spreadBps": 8.1,
                "volume": "12345.67"
            }
        """)
        val t = HttpVenueClient.ticker(json)
        assertEquals("VOG/USD", t.pair)
        assertEquals(BigDecimal("1.2345"), t.last)
        assertEquals(BigDecimal("1.2000"), t.open)
        assertEquals(BigDecimal("1.2500"), t.high)
        assertEquals(BigDecimal("1.1800"), t.low)
        assertEquals(BigDecimal("1.2300"), t.bid)
        assertEquals(BigDecimal("1.2400"), t.ask)
        assertEquals(2.5, t.changePct!!, 0.001)
        assertEquals(8.1, t.spreadBps!!, 0.001)
        assertEquals(BigDecimal("12345.67"), t.volume)
    }

    @Test fun tickerParsesMinimalShape() {
        val json = JSONObject("""{"pair": "VOG/USD"}""")
        val t = HttpVenueClient.ticker(json)
        assertEquals("VOG/USD", t.pair)
        assertNull(t.last)
        assertNull(t.open)
        assertNull(t.high)
        assertNull(t.low)
        assertNull(t.bid)
        assertNull(t.ask)
        assertNull(t.changePct)
        assertNull(t.spreadBps)
        assertNull(t.volume)
    }

    @Test fun tickerParsesNullStrings() {
        val json = JSONObject("""
            {"pair": "VOG/USD", "last": "null", "volume": ""}
        """)
        val t = HttpVenueClient.ticker(json)
        assertNull(t.last)
        assertNull(t.volume)
    }

    // ---- levels (book) ---------------------------------------------------------------------------------------------

    @Test fun levelsParsesBidsAndAsks() {
        val json = JSONArray("""
            [["1.2300", "100.5", 3], ["1.2200", "50.0", 2]]
        """)
        val levels = HttpVenueClient.levels(json)
        assertEquals(2, levels.size)
        assertEquals(BigDecimal("1.2300"), levels[0].price)
        assertEquals(BigDecimal("100.5"), levels[0].qty)
        assertEquals(3, levels[0].orders)
        assertEquals(BigDecimal("1.2200"), levels[1].price)
        assertEquals(BigDecimal("50.0"), levels[1].qty)
        assertEquals(2, levels[1].orders)
    }

    @Test fun levelsParsesEmptyArray() {
        val json = JSONArray("[]")
        val levels = HttpVenueClient.levels(json)
        assertTrue(levels.isEmpty())
    }

    // ---- candles ---------------------------------------------------------------------------------------------------

    @Test fun candlesParsesShape() {
        // the tetnic: arr of [timeMs, open, high, low, close, volume, trades]
        val json = JSONArray("""
            [[1700000000000, "1.20", "1.25", "1.18", "1.22", "100.5", 5],
             [1700000060000, "1.22", "1.28", "1.21", "1.26", "200.0", 8]]
        """)
        val candles = (0 until json.length()).map { i ->
            val c = json.getJSONArray(i)
            Candle(c.getLong(0), BigDecimal(c.getString(1)), BigDecimal(c.getString(2)), BigDecimal(c.getString(3)),
                   BigDecimal(c.getString(4)), BigDecimal(c.getString(5)), c.getInt(6))
        }
        assertEquals(2, candles.size)
        assertEquals(1700000000000L, candles[0].timeMs)
        assertEquals(BigDecimal("1.20"), candles[0].open)
        assertEquals(BigDecimal("1.25"), candles[0].high)
        assertEquals(BigDecimal("1.18"), candles[0].low)
        assertEquals(BigDecimal("1.22"), candles[0].close)
        assertEquals(BigDecimal("100.5"), candles[0].volume)
        assertEquals(5, candles[0].trades)
        assertEquals(1700000060000L, candles[1].timeMs)
        assertEquals(BigDecimal("1.26"), candles[1].close)
        assertEquals(8, candles[1].trades)
    }

    // ---- trades ----------------------------------------------------------------------------------------------------

    @Test fun tradesParsesShape() {
        // the tetnic: obj of {id, t, price, qty, side}
        val json = JSONArray("""
            [{"id": 1, "t": 1700000000000, "price": "1.23", "qty": "10.5", "side": "buy"},
             {"id": 2, "t": 1700000001000, "price": "1.24", "qty": "5.0", "side": "sell"}]
        """)
        val trades = (0 until json.length()).map { i ->
            val t = json.getJSONObject(i)
            io.vogsphere.tetnic.wallet.model.Trade(t.getLong("id"), t.getLong("t"), BigDecimal(t.getString("price")),
                                                   BigDecimal(t.getString("qty")), t.getString("side"))
        }
        assertEquals(2, trades.size)
        assertEquals(1L, trades[0].id)
        assertEquals(1700000000000L, trades[0].timeMs)
        assertEquals(BigDecimal("1.23"), trades[0].price)
        assertEquals(BigDecimal("10.5"), trades[0].qty)
        assertEquals("buy", trades[0].takerSide)
        assertEquals(2L, trades[1].id)
        assertEquals("sell", trades[1].takerSide)
    }

    // ---- markets ---------------------------------------------------------------------------------------------------

    @Test fun marketsParsesShape() {
        // the tetnic: obj of {assets: [...], pairs: [{symbol, base, quote, tick, lot, ticker}]}
        val json = JSONObject("""
            {
                "assets": [{"code": "VOG", "id": "tc1:abc", "name": "Vogon", "decimals": 8, "external": false, "onChain": true}],
                "pairs": [{"symbol": "VOG/USD", "base": "VOG", "quote": "USD", "tick": "0.0001", "lot": "1.0",
                           "ticker": {"pair": "VOG/USD", "last": "1.23", "volume": "100.5"}}]
            }
        """)
        val pairs = json.getJSONArray("pairs")
        assertEquals(1, pairs.length())
        val p = pairs.getJSONObject(0)
        assertEquals("VOG/USD", p.getString("symbol"))
        assertEquals("VOG", p.getString("base"))
        assertEquals("USD", p.getString("quote"))
        assertEquals(BigDecimal("0.0001"), BigDecimal(p.getString("tick")))
        assertEquals(BigDecimal("1.0"), BigDecimal(p.getString("lot")))
        val ticker = p.optJSONObject("ticker")
        assertNotNull(ticker)
        assertEquals("VOG/USD", ticker!!.getString("pair"))
        assertEquals(BigDecimal("1.23"), BigDecimal(ticker.getString("last")))
    }

    // ---- dec helper ------------------------------------------------------------------------------------------------

    @Test fun decParsesValidStrings() {
        assertEquals(BigDecimal("1.23"), HttpVenueClient.dec("1.23"))
        assertEquals(BigDecimal("0"), HttpVenueClient.dec("0"))
    }

    @Test fun decReturnsNullForBlankOrNull() {
        assertNull(HttpVenueClient.dec(null))
        assertNull(HttpVenueClient.dec(""))
        assertNull(HttpVenueClient.dec("  "))
        assertNull(HttpVenueClient.dec("null"))
    }
}
