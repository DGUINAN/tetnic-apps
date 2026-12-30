package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.wallet.Hardware
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareTest {
    // The answer of GET /api/admin/hardware/read as the tetnic writes it.
    private val json = """{"cpu":{"count":24,"load_1min":6.0,"load_5min":3.5,"load_15min":1.25},
        "memory":{"total_bytes":64000000000,"available_bytes":16000000000,"used_bytes":48000000000},
        "process":{"memory_bytes":2100000000,"threads":87,"heap_used_bytes":500000000,"heap_limit_bytes":2000000000,"uptime_seconds":7300},
        "disk":{"total_bytes":1000000000000,"free_bytes":250000000000},"uptime_seconds":260000,
        "graphics_cards":[{"name":"Tesla V100-SXM2-16GB","memory_used_mb":9000,"memory_total_mb":16000,"busy_percent":71.5,"temperature_c":61},{"temperature_c":40}]}"""

    @Test fun all() {
        val h = Hardware.parse(json)
        assertEquals(24, h.cpus); assertEquals(6.0, h.load1!!, 0.0); assertEquals(1.25, h.load15!!, 0.0)
        assertEquals(0.25f, h.cpuPart!!, 1e-6f); assertEquals(0.75f, h.memoryPart!!, 1e-6f); assertEquals(0.75f, h.diskPart!!, 1e-6f); assertEquals(0.25f, h.heapPart!!, 1e-6f)
        assertEquals(2_100_000_000L, h.ownMemory); assertEquals(87L, h.threads); assertEquals(7300L, h.ownUptime); assertEquals(260_000L, h.uptime)
        assertEquals(2, h.cards.size)
        assertEquals("Tesla V100-SXM2-16GB", h.cards[0].name)
        assertEquals(listOf("busy 71.5%", "memory total 16,000 MB", "memory used 9,000 MB", "temperature 61 °C"), h.cards[0].numbers.map { (k, v) -> Hardware.cardNumber(k, v) })
        assertEquals("", h.cards[1].name)
    }

    @Test fun whatIsNotToldIsNotShownAsZero() {
        val h = Hardware.parse("""{"cpu":{"count":8},"process":{"heap_used_bytes":1,"heap_limit_bytes":4}}""")
        assertEquals(8, h.cpus); assertNull(h.load1); assertNull(h.cpuPart)
        assertNull(h.memoryTotal); assertNull(h.memoryPart); assertNull(h.diskPart); assertNull(h.uptime); assertNull(h.ownMemory); assertNull(h.threads)
        assertEquals(0.25f, h.heapPart!!, 1e-6f); assertTrue(h.cards.isEmpty())
        val empty = Hardware.parse("{}")
        assertNull(empty.cpus); assertNull(empty.heapPart); assertTrue(empty.cards.isEmpty())
        assertNull(Hardware.part(5, 0)); assertNull(Hardware.part(null, 5)); assertNull(Hardware.part(-1, 5))
        assertEquals("more than there is reads as full", 1f, Hardware.part(9, 5)!!, 0f)
        // more work than processors: the gauge is full, not beyond
        assertEquals(1f, Hardware.parse("""{"cpu":{"count":4,"load_1min":9.5}}""").cpuPart!!, 0f)
    }

    @Test fun words() {
        assertEquals("just started", Hardware.ranFor(30)); assertEquals("12 min", Hardware.ranFor(12 * 60 + 5)); assertEquals("5 h", Hardware.ranFor(5 * 3600 + 100))
        assertEquals("1 day", Hardware.ranFor(86_400 + 5)); assertEquals("3 days", Hardware.ranFor(3 * 86_400 + 5))
        assertEquals("75%", Hardware.percent(0.75f)); assertEquals("0%", Hardware.percent(0.004f)); assertEquals("100%", Hardware.percent(1f))
        assertEquals("fan 2,400", Hardware.cardNumber("fan", 2400.0)); assertEquals("power 250 W", Hardware.cardNumber("power_watts", 250.0))
    }
}
