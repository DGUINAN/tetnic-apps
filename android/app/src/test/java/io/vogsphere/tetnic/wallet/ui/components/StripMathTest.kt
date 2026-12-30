package io.vogsphere.tetnic.wallet.ui.components

import io.vogsphere.tetnic.wallet.wallet.FleetRange
import io.vogsphere.tetnic.wallet.wallet.FleetWindow
import io.vogsphere.tetnic.wallet.wallet.MachineSum
import io.vogsphere.tetnic.wallet.wallet.Strip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The drawing decisions of the graph panel, tested where they are made: R3 (colour belongs to the thing, and the
 * eighth machine joins "others"), R1 (a gap adds nothing and never draws a zero), and the rule that two measures
 * never share a scale.
 */
class StripMathTest
{
    private val win = FleetWindow.of(FleetRange.SixHours, 1_767_000_000L)

    private fun machine(host: String) = MachineSum(
            host = host, members = listOf(host), groups = listOf("HOME"), reached = true, lastAnswerAt = 0L,
            tokensHandled = 0.0, tokensWritten = null, writesKnown = false, maxTemperatureC = null,
            meanLoadPercent = null, diskFree = null, diskFreeUnit = null, secondsWaiting = null,
            curves = emptyMap())

    private fun strip(name: String, parts: Map<String, List<Double?>>) =
            Strip(name, "calls", List(win.slots.size) { i -> parts.values.mapNotNull { it.getOrNull(i) }
                    .takeIf { it.isNotEmpty() }?.sum() }, parts)

    @Test fun aMachineKeepsItsColourAndTheEighthJoinsOthers()
    {
        val nine = (1..9).map { machine("host$it") }
        val colours = StripMath.colours(nine)
        assertEquals("the first seven each get their own colour", 7,
                nine.take(7).map { colours[it.host]!! }.distinct().size)
        // R3: the colour belongs to the machine, not to the order the answers arrived in.
        val shuffled = StripMath.colours(nine.reversed().shuffled(java.util.Random(7)))
        assertEquals("the same set of machines gives the same colours, in any order", colours, shuffled)
        assertEquals(StripMath.OTHERS, colours["host8"])
        assertEquals(StripMath.OTHERS, colours["host9"])

        val s = strip("live/calls", (1..9).associate { "host$it" to listOf(1.0, 2.0) })
        val stacked = StripMath.stacked(s, colours)
        assertEquals("the last two machines are one segment, not two", 8, stacked[0].size)
        assertEquals(2.0, stacked[0].first { it.first == StripMath.OTHERS }.second, 0.001)
    }

    @Test fun aGapAddsNothingAndNeverDrawsZero()
    {
        val s = strip("live/calls", mapOf(
                "atom" to listOf(4.0, null, 1.0),
                "mini" to listOf(null, 2.0, 3.0)))
        val stacked = StripMath.stacked(s, StripMath.colours(listOf(machine("atom"), machine("mini"))))
        val atom = StripMath.colours(listOf(machine("atom"), machine("mini")))["atom"]!!
        val mini = StripMath.colours(listOf(machine("atom"), machine("mini")))["mini"]!!
        assertEquals(listOf(atom), stacked[0].map { it.first })
        assertEquals(listOf(mini), stacked[1].map { it.first })
        assertEquals(4.0, stacked[2].sumOf { it.second }, 0.001)
        val line = StripMath.linePoints(listOf(4.0, null, 1.0), 4.0, 100f)
        assertNull("a line breaks at a gap, it does not fall to zero", line[1])
    }

    @Test fun eachStripScalesToItsOwnValues()
    {
        val big = strip("live/tokens_in", mapOf("atom" to listOf(1_000_000.0)))
        val small = strip("gpu/0/temperature_c", mapOf("atom" to listOf(60.0)))
        val bigScale = StripMath.scaleOf(StripMath.stacked(big, emptyMap()))
        val smallScale = StripMath.scaleOf(StripMath.stacked(small, emptyMap()))
        assertEquals(1_000_000.0, bigScale, 0.001)
        assertEquals(60.0, smallScale, 0.001)
        assertTrue("two measures never share a scale", bigScale != smallScale)
    }

    @Test fun theAxisIsTheWindowForEveryStrip()
    {
        val labels = StripMath.axisLabels(win, 6)
        assertEquals("one label every 30 minutes of 5-minute slots", 12, labels.size)
        assertEquals(win.from, labels[0])
        assertTrue(labels.all { it % win.step == 0L })
    }

    @Test fun hardwareIsNeverStacked()
    {
        val seven = (1..7).map { machine("card$it") }
        val colours = StripMath.colours(seven)
        val heat = strip("gpu/0/temperature_c", seven.associate { it.host to listOf(80.0) })
        assertFalse("seven cards at 80 degrees must not make a bar of 560", StripMath.stackedMeasure(heat.measure))
        assertEquals(80.0, StripMath.lineScale(heat), 0.001)
        assertTrue("activity is stacked", StripMath.stackedMeasure("live/tokens_in"))
    }

    @Test fun aMachineKeepsItsColourWhenAnotherIsAdded()
    {
        val first = StripMath.colours(listOf(machine("atom"), machine("mini")))
        val after = StripMath.colours(listOf(machine("aardvark"), machine("atom"), machine("mini")), first)
        assertEquals("the machines already in the fleet keep their colours", first["atom"], after["atom"])
        assertEquals(first["mini"], after["mini"])
        assertTrue("a new machine takes a free colour", after["aardvark"] != StripMath.OTHERS)
        assertEquals(3, after.values.distinct().size)
    }
}
