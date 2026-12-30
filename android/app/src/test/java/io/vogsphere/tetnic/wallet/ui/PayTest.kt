package io.vogsphere.tetnic.wallet.ui

import io.vogsphere.tetnic.wallet.ui.screens.minorOf
import io.vogsphere.tetnic.wallet.ui.screens.payerFor
import io.vogsphere.tetnic.wallet.ui.screens.readRecipient
import io.vogsphere.tetnic.wallet.wallet.KeptBy
import io.vogsphere.tetnic.wallet.wallet.Purse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PayTest {
    @Test fun `amounts as people write them`() {
        assertEquals(12_500_000_000L, minorOf("12.5")); assertEquals(12_500_000_000L, minorOf(" 12,5 ")); assertEquals(1L, minorOf("0.000000001"))
        for (bad in listOf("", "0", "0.0", "-1", "1e9", "1.2.3", "0.0000000001", "1,000.5", "99999999999")) assertNull(bad, minorOf(bad))
    }

    @Test fun `a wrong recipient is refused with a sentence`() {
        for (bad in listOf("hello world!", "tetnic:", "0x52908400098527886E0F7030069857D2E4169EE7", "1BvBMSEYstWetqTFn5Au4m4GFg7xJaNVN2")) assertTrue(bad, readRecipient(bad).isFailure)
        assertEquals("This is not a whole wallet address. Scan or copy it again.", readRecipient("1BvBMSEYstWetqTFn5Au4m4GFg7xJaNVN2").exceptionOrNull()!!.message)
    }

    private fun address(chain: Int, n0: Int = 0): String {
        val sha = java.security.MessageDigest.getInstance("SHA-256")
        val raw = ByteArray(52) { if (it < 32) chain.toByte() else (it + n0).toByte() }
        var n = java.math.BigInteger(1, raw + sha.digest(sha.digest(raw + "TET".toByteArray())).copyOfRange(0, 4)); val sb = StringBuilder()
        while (n.signum() > 0) { val (q, r) = n.divideAndRemainder(java.math.BigInteger.valueOf(58)); sb.append("123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"[r.toInt()]); n = q }
        return sb.reverse().toString()
    }

    @Test fun `a good address is read in every form, and one wrong letter is found`() {
        val a = address(7)
        for (form in listOf(a, "tetnic:$a", "b58:$a", " tetnic:b58:$a\n", a.chunked(4).joinToString(" "))) assertTrue(form, readRecipient(form).isSuccess)
        assertEquals(5L, readRecipient("tetnic:$a?amount=5").getOrThrow().amount!!.toLong())
        val wrong = a.dropLast(1) + (if (a.last() == '2') '3' else '2')
        assertEquals("One letter of this address is wrong. Scan or copy it again.", readRecipient(wrong).exceptionOrNull()!!.message)
    }

    @Test fun `the app never pays from someone else's wallet by itself`() {
        fun purse(name: String, at: String, balance: Long, mine: Boolean) = Purse(KeptBy.Tetnic, at, name, "t", balance, 0, mine)
        val rich = purse("a stranger's", address(7), 1_000_000, false); val poor = purse("mine", address(7, 1), 5, true)
        val better = purse("mine too", address(7, 2), 50, true); val far = purse("mine, other group", address(8), 9, true)
        val shop = address(7, 3); val all = listOf(rich, poor, better, far)
        assertEquals(better, payerFor(all, far.address, shop))                  // scanned: another group, my fullest wallet there
        assertEquals(poor, payerFor(all, poor.address, shop))                   // the one I picked stays
        assertEquals(poor, payerFor(all, null, null))
        assertEquals(poor, payerFor(all, far.address, better.address))          // not from the wallet that gets it
        assertEquals(far, payerFor(listOf(rich, far), far.address, shop))       // none of mine there: no change, and the page says why
        assertNull(payerFor(listOf(rich), null, shop)); assertNull(payerFor(listOf(rich), null, null))
        assertEquals(rich, payerFor(all, rich.address, shop))                   // picked on purpose, by an administrator
    }
}
