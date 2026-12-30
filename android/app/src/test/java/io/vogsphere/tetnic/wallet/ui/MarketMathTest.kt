package io.vogsphere.tetnic.wallet.ui

import io.vogsphere.tetnic.wallet.model.Candle
import io.vogsphere.tetnic.wallet.ui.components.joinCandles
import io.vogsphere.tetnic.wallet.ui.components.niceStep
import io.vogsphere.tetnic.wallet.ui.components.priceDigits
import io.vogsphere.tetnic.wallet.ui.components.shortNumber
import io.vogsphere.tetnic.wallet.ui.screens.ago
import io.vogsphere.tetnic.wallet.ui.screens.localHour
import io.vogsphere.tetnic.wallet.wallet.KeyBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class MarketMathTest {
    private fun c(t: Long, o: Int, h: Int, l: Int, cl: Int) = Candle(t, BigDecimal(o), BigDecimal(h), BigDecimal(l), BigDecimal(cl), BigDecimal(2), 1)

    @Test fun joinedCandlesKeepOpenCloseAndExtremes() {
        val j = joinCandles(listOf(c(0, 9, 9, 9, 9), c(1, 1, 5, 1, 2), c(2, 2, 3, 0, 3), c(3, 3, 4, 3, 4), c(4, 4, 8, 4, 7)), 2)
        // 5 candles in 2: each covers 3, so only the newest whole one is left besides nothing half
        assertEquals(1, j.size)
        assertEquals(listOf(2L, 2, 8, 0, 7, 6), listOf(j[0].timeMs, j[0].open.toLong(), j[0].high.toLong(), j[0].low.toLong(), j[0].close.toLong(), j[0].volume.toLong()))
    }
    @Test fun fewCandlesStayAsTheyAre() { val l = listOf(c(0, 1, 1, 1, 1)); assertEquals(l, joinCandles(l, 48)) }
    @Test fun digitsFollowTheRange() { assertEquals(7, priceDigits(0.00023, 0.00026)); assertEquals(0, priceDigits(1000.0, 5000.0)); assertEquals(2, priceDigits(0.0, 0.0)) }
    @Test fun shortNumbers() { assertEquals("679K", shortNumber(678560.0)); assertEquals("41.2K", shortNumber(41200.0)); assertEquals("1.2M", shortNumber(1.2e6)); assertEquals("2M", shortNumber(2e6)) }
    @Test fun smallNumbersKeepTwoFigures() { assertEquals(listOf("0.025", "0.05", "0.075", "0.37", "0.0033", "0"), listOf(0.025, 0.05, 0.075, 0.3749, 0.00331, 0.0).map { shortNumber(it) }) }
    @Test fun steps() { assertEquals(200.0, niceStep(150.0), 1e-9); assertEquals(0.25, niceStep(0.21), 1e-9); assertEquals(1.0, niceStep(0.0), 0.0) }
    @Test fun balanceIsInBillionths() {
        val b = KeyBalance.parse("""{"empty":false,"covered_by":"free plan free","values":[{"currency":"root","left":"4939290000"}],"plans":[{"plan":"free","name":"Free","free":true,"until":"2026-12-26T00:00:00Z"}]}""")
        assertEquals(0, BigDecimal("4.93929").compareTo(b.left[0].amount)); assertEquals("2026-12-26", b.plans[0].until); assertNull(b.home)
    }
    @Test fun hoursAreThoseOfThePhone() { assertEquals("04", localHour("2026-12-16T20", java.time.ZoneId.of("+08:00"))); assertEquals("odd", localHour("odd")) }
    @Test fun howLongAgo() { assertEquals("active 12 min ago", ago("1000000", 1000000 + 12 * 60_000L)); assertEquals("active 3 h ago", ago("1970-01-01T00:00:01Z", 3 * 3_600_000L + 1000)); assertEquals("", ago("", 5)); assertEquals("", ago("0", 5)) }
    @Test fun keyOfAnotherGroup() = assertEquals("g1", KeyBalance.parse("""{"home":"g1","note":"x"}""").home)
}
