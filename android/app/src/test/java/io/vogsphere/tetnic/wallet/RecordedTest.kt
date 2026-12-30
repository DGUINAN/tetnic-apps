package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.wallet.Recorded
import io.vogsphere.tetnic.wallet.wallet.RecordedGraph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordedTest {
    private fun one(name: String, vararg v: Pair<Long, Any>) =
        """{"name":"$name","unit":"","step_seconds":60,"points":[${v.joinToString(",") { "[${it.first},${it.second}]" }}]}"""
    private fun of(vararg s: String) = Recorded.graphs(Recorded.series("""{"series":[${s.joinToString(",")}]}"""))

    @Test fun `the list is an array of curves, as the store answers it`() {
        assertEquals(listOf("live/calls", "gpu/0/power"), Recorded.names("""[{"name":"live/calls","unit":"call"},{"name":"gpu/0/power","unit":"watt"}]"""))
        assertEquals(emptyList<String>(), Recorded.names("[]"))
    }

    @Test fun `seconds become milliseconds, megabytes gigabytes, and a gap stays a gap`() {
        val g = of(one("gpu/0/memory_used", 60L to 2048, 240L to 4096.0)).single()
        assertEquals(listOf(60_000L to 2.0, 240_000L to 4.0), g.curves.single().points)
        assertEquals("used", g.curves.single().name)
    }

    @Test fun `two cards are two lines in one graph`() {
        val g = of(one("gpu/1/power", 60L to 90), one("gpu/0/power", 60L to 80)).single()
        assertEquals(listOf("card 1", "card 2"), g.curves.map { it.name })
        assertEquals(80.0, g.curves[0].points[0].second, 0.0)
    }

    @Test fun `a curve without points, or with a name nobody knows, makes no graph`() {
        assertTrue(of(one("live/calls"), one("something/new", 60L to 1)).isEmpty())
    }

    @Test fun `the peak that comes along is not drawn as a second graph`() {
        assertEquals(1, of(one("gpu/0/temperature", 60L to 60), one("gpu/0/temperature/peak", 60L to 70)).size)
    }

    @Test fun `the busiest models are shown and the title says how many there are`() {
        val g = of(*(1..6).map { one("model/m$it/tokens_out", 60L to it * 10) }.toTypedArray()).single()
        assertEquals(listOf("m6", "m5", "m4", "m3"), g.curves.map { it.name })
        assertTrue(g.title, g.title.contains("busiest 4 of 6"))
        assertEquals(RecordedGraph.Part.Models, g.part)
    }

    @Test fun `a model name with strokes in it stays whole`() {
        assertEquals("org/name", of(one("model/org/name/calls", 60L to 1)).single().curves.single().name)
        assertNull(of(one("live/calls", 60L to 1)).single().top)
    }

    @Test fun `every currency has its own graph of what was traded`() {
        val g = of(one("exchange/volume/TET", 60L to 1.5), one("exchange/volume/BTC", 60L to 0.25))
        assertEquals(listOf(" BTC", " TET"), g.map { it.unit })
        assertEquals(1.5, g[1].curves.single().points.single().second, 0.0)
    }

    @Test fun `the group says how its figures were put together and who is missing`() {
        val g = Recorded.group("""{"members_asked":4,"members_answered":3,"missing":[{"member":"8vv","reason":"cannot be reached"}],"series":[
            {"name":"gpu/power","unit":"watt","statistic":"sum","step_seconds":60,"points":[[60,600,3]]},
            {"name":"gpu/temperature","unit":"degC","statistic":"highest","step_seconds":60,"points":[[60,71,3]]}]}""")
        assertEquals(listOf("Graphics card, temperature, highest", "Graphics card, power, together"), g.graphs.map { it.title })
        assertEquals(600.0, g.graphs[1].curves.single().points.single().second, 0.0)
        assertEquals(listOf("8vv" to "cannot be reached"), g.missing)
        assertEquals(3, g.answered)
    }

    @Test fun `a slash in a model's name is written as a slash`() {
        assertEquals("Qwen/27B", of(one("model/Qwen%2F27B/calls", 60L to 1)).single().curves.single().name)
    }
}
