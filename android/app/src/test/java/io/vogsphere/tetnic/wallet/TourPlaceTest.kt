package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.ui.components.tourPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Jag's card never lies on the element it explains (seen on the phone, 2026-12-20: Home's four buttons were covered). */
class TourPlaceTest {
    private fun free(host: Float, card: Float, top: Float, bottom: Float) {
        val p = tourPlace(host, card, top, bottom); val t = top + p.shift; val b = bottom + p.shift
        val where = "host $host card $card element $top..$bottom -> $p"
        assertTrue("on the page: $where", t >= -0.5f && b <= host + 0.5f)
        assertTrue("not under the card: $where", if (p.below) b <= host - card + 0.5f else t >= card - 0.5f)
    }

    @Test fun theFourButtonsOfHome() = free(1235f, 690f, 675f, 805f)

    @Test fun everyPlaceOnEveryPage() {
        for (host in listOf(900f, 1235f, 2100f)) for (card in listOf(300f, 690f, 800f)) for (tall in listOf(20f, 130f, host - card - 1f).filter { it < host - card }) {
            var top = 0f
            while (top + tall <= host) { free(host, card, top, top + tall); top += 7f }
        }
    }

    @Test fun nothingMovesWhenThereIsRoom() {
        assertEquals(0f, tourPlace(1235f, 500f, 0f, 400f).shift); assertEquals(0f, tourPlace(1235f, 500f, 900f, 1100f).shift)
    }

    @Test fun aTallElementShowsItsBeginning() {
        val p = tourPlace(1235f, 690f, 200f, 1100f); assertTrue(p.below); assertEquals(-200f, p.shift)
    }
}
