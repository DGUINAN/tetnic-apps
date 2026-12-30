package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.ui.screens.minorOf
import io.vogsphere.tetnic.wallet.ui.screens.sameChain
import io.vogsphere.tetnic.wallet.ui.screens.shortAddress
import io.vogsphere.tetnic.wallet.wallet.KeptBy
import io.vogsphere.tetnic.wallet.wallet.WalletClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the tetnics answer about wallets, read as the pages show it. The answers are taken from a trial group. */
class WalletClientTest {
    private val a = "8KwFU7gwZ6RB23fTrkEfxa3bkGoocFugxWH1MCNL7fL6PbpybjVT5NZvdvdHEmEtz7x2ztS3je2x"
    private val b = "8KwFU7gwZ6RB23fTrkEfxa3bkGoocFugxWH1MCNL7fL6JgS3vvm2bBqhEiMrhMopyr6jYijt9p5S"
    private val elsewhere = "4RzyowGcNosPtkRf53HD2q3HmWam2W8Y4xCL2aZCgzVTgs2LEJX9QAYo7DNXuW4kzfrdZ66NbssPK"

    @Test fun wallets() {
        val w = WalletClient.parseList("""{"decimals":9,"wallets":[{"address":"$a","name":"Daily","balance":1000000001527,"sends":16,"kept_by":"tetnic","mine":false}]}""", "t1").single()
        assertEquals(KeptBy.Tetnic, w.keptBy); assertEquals("1000.000001527", w.amount.toPlainString()); assertEquals("t1", w.tetnic); assertFalse(w.mine)
        assertTrue(WalletClient.parseList("""{"wallets":[]}""", "t1").isEmpty())
    }

    @Test fun history() {
        val h = WalletClient.parseHistory("""{"steps":[{"epoch":31,"change":1000,"balance":1500,"with":[]},{"epoch":27,"change":-16,"balance":500,"with":["$b"]}],"next":12,"complete":true}""")
        assertEquals(listOf(1000L, -16L), h.steps.map { it.change }); assertEquals(listOf(b), h.steps[1].others); assertEquals(12L, h.next); assertTrue(h.complete)
    }

    @Test fun payments() {
        val p = WalletClient.parsePaid("""{"ok":true,"epoch":33,"from":"$b","balance":87500000000,"sends":2}""")
        assertEquals(33L, p.epoch); assertEquals(87_500_000_000L, p.balance)
        assertNull(WalletClient.parsePaid("""{"ok":true,"again":true,"epoch":null}""").balance)
    }

    @Test fun refusalsAreSentences() {
        assertEquals("There is not enough in this wallet.", WalletClient.refusal(422, """{"error":"there is not enough in this wallet"}"""))
        assertEquals("This tetnic has no wallets yet. It needs a newer version.", WalletClient.refusal(404, "<html>"))
        assertEquals("The tetnic could not do that.", WalletClient.refusal(500, ""))
    }

    @Test fun onlyWalletsOfTheSameGroup() {
        assertTrue(sameChain(a, b)); assertFalse(sameChain(a, elsewhere)); assertFalse(sameChain(a, "nonsense"))
    }

    @Test fun aTetnicThatDoesNotAnswerKeepsItsWallets() {
        val daily = io.vogsphere.tetnic.wallet.wallet.Purse(KeptBy.Tetnic, a, "Daily", "t1", 5, 1)
        val other = io.vogsphere.tetnic.wallet.wallet.Purse(KeptBy.Tetnic, elsewhere, "Shop", "t2", 7, 1)
        val before = io.vogsphere.tetnic.wallet.ui.screens.WalletsOf(listOf(daily, other), emptyMap())
        val silent = io.vogsphere.tetnic.wallet.ui.screens.WalletsOf(listOf(other), mapOf("t1" to "This tetnic cannot be reached."))
        assertEquals(listOf(other, daily), io.vogsphere.tetnic.wallet.ui.screens.keepWhatWasThere(before, silent).all)
        assertEquals(listOf(other), io.vogsphere.tetnic.wallet.ui.screens.keepWhatWasThere(before, io.vogsphere.tetnic.wallet.ui.screens.WalletsOf(listOf(other), emptyMap())).all)
    }

    @Test fun aWalletOnThePhoneStaysWhenNoTetnicAnswers() {
        val e = io.vogsphere.tetnic.wallet.wallet.TetnicEntry(id = "t1", url = "http://127.0.0.1:1", keychainRoot = "ab".repeat(32), tokenLabel = "T", token = "x")
        val here = io.vogsphere.tetnic.wallet.wallet.Purse(KeptBy.Phone, a, "Test", "t1", 0, 0, known = false)
        val got = io.vogsphere.tetnic.wallet.ui.screens.readWallets(listOf(e), { throw java.io.IOException("no line") }, { listOf(here) })
        assertEquals(listOf(here), got.all); assertTrue(got.troubles.isNotEmpty())
        // What was read before the line went down stays, with its amount.
        val before = io.vogsphere.tetnic.wallet.ui.screens.WalletsOf(listOf(here.copy(balance = 7, known = true)), emptyMap())
        assertEquals(before.all, io.vogsphere.tetnic.wallet.ui.screens.keepWhatWasThere(before, got).all)
        // A tetnic that answers: nothing is taken from the list without a line.
        assertEquals(before.all, io.vogsphere.tetnic.wallet.ui.screens.readWallets(listOf(e), { before.all }, { listOf(here) }).all)
    }

    @Test fun amounts() {
        assertEquals(12_500_000_000L, minorOf("12.5")); assertEquals(12_500_000_000L, minorOf("12,5")); assertEquals(1L, minorOf("0.000000001"))
        assertNull(minorOf("0")); assertNull(minorOf("1.0000000001")); assertNull(minorOf("-1")); assertNull(minorOf("99999999999999"))
        assertNull("a thousand or one", minorOf("1,000")); assertNull(minorOf("12,345,678")); assertEquals(125_000_000L, minorOf("0,125")); assertEquals(1_250_000_000L, minorOf("1,25"))
    }

    /** Two wallets of one group begin with the same 44 letters; what people see of them has to differ. */
    @Test fun theBrightLettersAreTheWalletsOwn() {
        assertEquals(a.take(44), b.take(44))
        assertEquals("PbpybjV…".dropLast(2) + "…S3je2x", shortAddress(a)); assertEquals("JgS3vv…jt9p5S", shortAddress(b))
        fun bright(x: String) = io.vogsphere.tetnic.wallet.ui.screens.inFours(x).let { t -> t.spanStyles.filter { it.item.color == io.vogsphere.tetnic.wallet.ui.theme.Tet.Ink }.joinToString(" ") { t.text.substring(it.start, it.end) } }
        assertEquals("Pbpy bjVT ts3j e2x".replace("ts3j e2x", a.chunked(4).takeLast(2).joinToString(" ")), bright(a)); assertFalse(bright(a) == bright(b))
    }
}
