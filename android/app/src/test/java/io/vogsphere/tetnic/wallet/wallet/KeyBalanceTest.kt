package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class KeyBalanceTest {
    @Test fun `loaded, used and left, and the plans in full`() {
        val b = KeyBalance.parse("""{"empty":false,"covered_by":"loaded value","values":[{"currency":"group","loaded":"4000000000","used":"1000000000","left":"3000000000"}],"charging":true,
          "plans":[{"plan":"basic","name":"Basic","free":false,"included_tokens":1000,"included_used":250,"until":"2027-01-01T00:00:00Z",
             "terms":{"id":"basic","name":"Basic","about":"for one person","currency":"group","fee":{"amount":"5","every":"month"},"included":{"tokens":1000,"every":"day"},"use":[{"for":"model:*","read":"0.5","written":"1.5"}]}}],
          "offers":[{"id":"free","name":"Free","currency":"group","ends":null,"use":[{"for":"*","free":true}]}],
          "last_loads":[{"time":"2026-12-17T00:00:00Z","amount":"4000000000","currency":"group","note":"gift"}]}""")
        val v = b.left.single(); assertEquals(0, v.loaded.compareTo(BigDecimal(4))); assertEquals(0, v.used.compareTo(BigDecimal(1))); assertEquals(0.75f, v.part, 0.001f)
        val p = b.plans.single(); assertEquals("5" to "month", p.fee); assertEquals("day", p.includedEvery); assertEquals(250L, p.includedUsed); assertEquals("2027-01-01", p.until); assertEquals(false, p.free)
        assertEquals(listOf("Every model: 0.5 read, 1.5 written, for a million tokens"), p.prices)
        val o = b.offers.single(); assertEquals(true, o.free); assertNull(o.fee); assertNull(o.until); assertEquals("gift", b.loads.single().note)
    }

    @Test fun `an older tetnic tells less`() {
        val b = KeyBalance.parse("""{"covered_by":null,"values":[{"currency":"group","left":"5"}],"plans":[{"plan":"a","name":"A","free":true,"included_tokens":0,"until":null}]}""")
        assertEquals(1f, b.left.single().part); assertEquals(true, b.plans.single().free); assertEquals(0, b.offers.size)
    }
}
