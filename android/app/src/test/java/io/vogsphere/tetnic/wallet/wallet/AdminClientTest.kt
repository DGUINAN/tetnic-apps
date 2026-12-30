package io.vogsphere.tetnic.wallet.wallet

import io.vogsphere.tetnic.wallet.ui.Dest
import io.vogsphere.tetnic.wallet.ui.components.runs
import io.vogsphere.tetnic.wallet.ui.Persona
import io.vogsphere.tetnic.wallet.ui.screens.usageByTetnic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The answers are cut from those of build 212 (2026-12-17). */
class AdminClientTest {
    @Test fun tabsFollowTheRole() {
        assertFalse(Dest.Admin in Persona.Everything.tabs(null)); assertFalse(Dest.Admin in Persona.Everything.tabs(Rights(false))); assertTrue(Dest.Admin in Persona.Everything.tabs(Rights(true)))
        assertTrue(Dest.Markets in Persona.Everything.tabs(Rights(false)))   // not told: nothing is hidden
        assertFalse(Dest.Markets in Persona.Everything.tabs(Rights(false, setOf("inference")))); assertTrue(Dest.Markets in Persona.Everything.tabs(Rights(true, setOf("admin"))))
    }

    @Test fun everybodysKeysAndMine() {
        val all = AdminClient.keys("""{"tokens":[{"h":"81e3","label":"granted by phone 6cf96cbbaff50d5a (approval d56f)","owner":"","createdUtc":5,"revoked":false,"roles":["exchange","admin"],"calls":4,"tokens_in":4000,"tokens_out":2000}]}""")
        assertEquals("Phone key 6cf96c", all[0].label); assertEquals(listOf("exchange", "admin"), all[0].roles); assertEquals(4000, all[0].read); assertNull(all[0].use)
        assertEquals("laptop", AdminClient.withNames(all, """{"sessions":[{"h":"81e3","name":"laptop"}]}""")[0].label); assertEquals("Phone key 6cf96c", AdminClient.withNames(all, "{}")[0].label)
        val mine = AdminClient.keys("""{"subject":"x","tokens":[{"h":"c0","label":"l","name":"Bootstrap","createdUtc":7,"revoked":false,"self":true,"calls":99,"tokens_out":99,"hours":["2026-12-16T01","2026-12-16T02"],"series":{"tokens_in":[1,2],"tokens_out":[3,4],"calls":[1,0]}}]}""")
        assertEquals("Bootstrap", mine[0].label); assertEquals(listOf(1L, 3L, 7L), listOf(mine[0].calls, mine[0].read, mine[0].written)); assertTrue(mine[0].self)
    }

    @Test fun healthSaysWhatToDo() {
        val h = AdminClient.parseHealth("""{"latest":{"at":9,"consensus":{"online":true,"required":2,"commissioned":3,"status":"ok"},"disk":[{"percentFree":13,"totalBytes":19682557952,"status":"warning","action":"free space"}],"engine":{"answered":false,"answeredMillis":3000,"status":"critical","problem":"did not answer"},"status":"critical"},"history":[{"at":1,"heapFraction":0.018,"threads":138,"percentFree":18}]}""")
        assertEquals("critical", h.status); assertEquals("3 members, 2 needed, online", h.lines[0].says); assertEquals("did not answer", h.lines[1].says); assertEquals("free space", h.lines[2].advice)
        assertNull(h.history[0].engineMs); assertEquals(1.8, h.history[0].heap!!, 1e-9)
    }

    @Test fun builtInNotesAreOneLine() {
        fun line(vararg ok: Boolean) = AdminClient.parseHealth("""{"latest":{"anchorMemories":[${ok.joinToString(",") { """{"name":"n","shipped":5,"onChain":0,"ok":$it}""" }}]}}""").lines.single()
        assertEquals("1 of 3 are on the chain", line(true, false, false).says); assertEquals("ok", line(true, true).status)
    }

    @Test fun cardsWithoutEverySensor() {
        val m = AdminClient.parseMachine("""{"processors":16,"load_average":{"1min":"0.02"},"memory":{"MemTotal_gb":33.6,"MemAvailable_gb":31.4},"disk":{"free_gb":2.6,"size_gb":19.7},"graphics_cards":[{"name":"AMD 0x1638","busy_percent":3.0}]}""")
        assertEquals(0.02, m.load!!, 1e-9); assertEquals(3.0, m.cards[0].busy!!, 1e-9); assertNull(m.cards[0].watts)
    }

    @Test fun engineWithAndWithoutStatistics() {
        assertNull(AdminClient.parseEngine("""{"enabled":false}"""))
        val e = AdminClient.parseEngine("""{"enabled":true,"slot_ms":60000,"overview":{"requests":4,"ttft_p50_ms":null,"decode_tps_p50":51.6},"series":[{"t":60000,"requests":2,"decode_tps_p50":null}]}""")!!
        assertNull(e.firstWordMs); assertEquals(51.6, e.perSecond!!, 1e-9); assertNull(e.points[0].perSecond)
    }

    @Test fun whereAModelThinks() {
        val m = AdminClient.parseModels("""{"data":[{"id":"eddie","kind":"LOCAL","owned_by":"tetnic"},{"id":"o","kind":"LOCAL","owned_by":"tetnic-proxy","description":"outside"},{"id":"s","kind":"LIVING","model":"eddie"},{"id":"jax@ai-1"}]}""")
        assertEquals(listOf(Thinks.Here, Thinks.Outside, Thinks.Session, Thinks.Route), m.map { it.thinks }); assertEquals("eddie", m[2].about)
    }

    @Test fun aHoleBreaksTheLine() {
        assertEquals(listOf(2, 2), runs(listOf(0L to 1.0, 10L to 1.0, 100L to 1.0, 110L to 1.0)).map { it.size })
        assertEquals(listOf(1, 1), runs(listOf(0L to 1.0, 10L to null, 20L to 1.0)).map { it.size })
        assertTrue(runs(emptyList()).isEmpty())
    }

    @Test fun hoursOfTwoTetnicsStandUnderEachOther() {
        fun u(h: List<String>, v: List<Long>) = TokenUsage("", "", "", h, v, emptyList(), emptyList(), emptyMap(), emptyMap(), emptyList())
        val (hours, rows) = usageByTetnic(listOf("a" to u(listOf("T01", "T02"), listOf(1, 2)), "b" to u(listOf("T02", "T03"), listOf(5, 6))))
        assertEquals(listOf("T02", "T03"), hours); assertEquals(listOf(2L, 0L), rows[0].second); assertEquals(listOf(5L, 6L), rows[1].second)
    }

    @Test fun aNewPlanIsWhatTheTetnicTakes() {
        val o = AdminClient.newPlan(" Pay for words! ", "1.5", "6", 1000, setOf("pay-for-words"))
        assertEquals("pay-for-words-2", o.getString("id")); assertEquals("Pay for words!", o.getString("name"))
        assertEquals(1000, o.getJSONObject("included").getLong("tokens"))
        assertEquals("1.5", o.getJSONArray("use").getJSONObject(0).getString("read"))
        assertEquals(false, AdminClient.newPlan("x", "1", "1", 0, emptySet()).has("included"))
        val back = io.vogsphere.tetnic.wallet.wallet.KeyBalance.allPlans("""{"plans":[$o]}""")[0]
        assertEquals("pay-for-words-2", back.id); assertEquals(null, back.until); assertEquals(false, back.free)
    }
}
