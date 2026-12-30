package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.ui.screens.FlightMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlightMathTest {
    private val empty = listOf("Sha256Artifact", "BlockHeader")

    @Test fun whatABlockCarriesMakesItBiggerAndBrighter() {
        assertEquals(0, FlightMath.carried(empty)); assertEquals(0, FlightMath.carried(emptyList()))
        assertEquals(3, FlightMath.carried(empty + listOf("AIIntent", "AICommit", "WalletTransfer42s")))
        assertEquals(0f, FlightMath.load(0), 0f); assertEquals(0f, FlightMath.load(-3), 0f)
        val loads = (0..40).map { FlightMath.load(it) }
        assertTrue("more is never less", loads.zipWithNext().all { (a, b) -> b >= a }); assertTrue(loads.all { it in 0f..1f })
        assertTrue("the first entries count most", loads[1] - loads[0] > loads[9] - loads[8])
        // size: within bounds that keep neighbours apart (they stand 2.15 from each other), growing with the load and nearness
        val sizes = (0..40).map { FlightMath.half(it, 0f) }
        assertTrue(sizes.zipWithNext().all { (a, b) -> b >= a }); assertTrue(sizes.first() >= 0.39f); assertTrue(FlightMath.half(1000, 1f) <= 0.77f)
        assertTrue(FlightMath.half(4, 1f) > FlightMath.half(4, 0f))
        assertEquals(0f, FlightMath.half(4, 1f, grown = 0f), 0f); assertEquals(FlightMath.half(4, 1f) / 2, FlightMath.half(4, 1f, grown = 0.5f), 1e-6f)
        // brightness: an empty one is dim but there, a full one shines, the one in front is never dim
        assertEquals(0.5f, FlightMath.bright(0), 1e-6f); assertTrue(FlightMath.bright(12) > 0.9f); assertTrue(FlightMath.bright(1000) <= 1f)
        assertEquals(1f, FlightMath.bright(0, near = 1f), 1e-6f); assertTrue(FlightMath.bright(3) > FlightMath.bright(1))
    }

    @Test fun distance() {
        assertEquals(1f, FlightMath.near(0f), 0f); assertTrue(FlightMath.near(1f) < 0.3f); assertEquals(FlightMath.near(-2f), FlightMath.near(2f), 0f)
        assertEquals(1f, FlightMath.fog(0f), 0f); assertTrue(FlightMath.fog(8.5f) < 0.4f); assertTrue(FlightMath.fog(24f) > 0.02f)
        assertEquals("behind the eye it is gone", 0f, FlightMath.fog(-0.9f), 0f); assertTrue(FlightMath.fog(-0.4f) in 0.01f..0.99f)
        assertTrue((0..30).map { FlightMath.fog(it.toFloat()) }.zipWithNext().all { (a, b) -> b < a })
    }

    @Test fun aNewBlockArrivesAndItsSignersLightUpOneByOne() {
        assertEquals(0f, FlightMath.arrived(0f, false), 0f); assertEquals(1f, FlightMath.arrived(FlightMath.ARRIVES, false), 0f); assertEquals(1f, FlightMath.arrived(99f, false), 0f)
        assertTrue("fast at first, soft at the end", FlightMath.arrived(FlightMath.ARRIVES / 2, false) > 0.8f)
        assertEquals(0f, FlightMath.arrived(-1f, false), 0f)
        assertEquals("nothing moves: it is simply there", 1f, FlightMath.arrived(0f, true), 0f)

        assertEquals("a block that was there shows all", 6, FlightMath.lit(6, null, false))
        assertEquals(0, FlightMath.lit(6, 0.5f, false)); assertEquals(0, FlightMath.lit(6, FlightMath.LIGHTS_FROM - 0.01f, false))
        assertEquals(1, FlightMath.lit(6, FlightMath.LIGHTS_FROM, false))
        assertEquals(3, FlightMath.lit(6, FlightMath.LIGHTS_FROM + 2.5f * FlightMath.LIGHT_EVERY, false))
        assertEquals(6, FlightMath.lit(6, 60f, false)); assertEquals(0, FlightMath.lit(0, 60f, false))
        assertEquals(6, FlightMath.lit(6, 0f, true))
        val steps = (0..200).map { FlightMath.lit(8, it * 0.05f, false) }
        assertTrue("never one goes out again", steps.zipWithNext().all { (a, b) -> b >= a }); assertTrue("one at a time", steps.zipWithNext().all { (a, b) -> b - a <= 1 })
    }

    @Test fun itMovesOnlyWhileItIsLookedAt() {
        assertEquals(1f, FlightMath.seen(380f, 380f), 0f); assertEquals(0.5f, FlightMath.seen(190f, 380f), 0f)
        assertEquals(0f, FlightMath.seen(0f, 380f), 0f); assertEquals(0f, FlightMath.seen(10f, 0f), 0f); assertEquals(1f, FlightMath.seen(500f, 380f), 0f)
        assertTrue(FlightMath.runs(false, 1f)); assertTrue(FlightMath.runs(false, 0.3f))
        assertFalse("scrolled away", FlightMath.runs(false, 0f)); assertFalse(FlightMath.runs(false, 0.02f))
        assertFalse("reduce motion", FlightMath.runs(true, 1f))
        assertEquals(FlightMath.breath(0f, true), FlightMath.breath(7f, true), 0f)
        assertTrue((0..100).all { FlightMath.breath(it * 0.1f, false) in 0.2f..0.5f })
    }
}
