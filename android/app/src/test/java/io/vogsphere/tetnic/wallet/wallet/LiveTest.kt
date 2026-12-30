package io.vogsphere.tetnic.wallet.wallet

import io.vogsphere.tetnic.wallet.ui.screens.LiveTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveTest {
    private fun live(from: Long, until: Long, written: String) = AdminClient.parseLive("""{"from":$from,"until":$until,"read":$written,"written":$written,"cached":[],"errors":[],"routes_out":[],"calls":{"chat":$written},
        "connections":4,"running":[{"who":"Ann","model":"m","where":"route","seconds":2.5,"first_word_ms":null,"written":0,"per_second":null}],"playground":[{"name":"p","model":"m","state":"RUNNING","at_work":true,"last_active":5}]}""")

    @Test fun `seconds are counted once, also when two answers overlap`() {
        val t = LiveTrack()
        t.add(live(100, 104, "[1,1,1,1,1]")); t.add(live(103, 109, "[1,1,1,1,1,1,1]"))
        assertEquals(10.0, t.total("written"), 0.0); assertEquals(109L, t.until)
        assertEquals(listOf(100_000L to 1.0, 105_000L to 1.0), t.perSecond("written")); assertEquals(listOf("call:chat"), t.kinds())
        val l = live(1, 1, "[0]"); assertEquals(4, l.connections); assertNull(l.running[0].perSecond); assertEquals("route", l.running[0].where)
    }
}
