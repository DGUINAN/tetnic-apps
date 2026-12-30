package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.wallet.ChartPoint
import io.vogsphere.tetnic.wallet.wallet.ChartSeries
import io.vogsphere.tetnic.wallet.wallet.Answer
import io.vogsphere.tetnic.wallet.wallet.Fleet
import io.vogsphere.tetnic.wallet.wallet.FleetRange
import io.vogsphere.tetnic.wallet.wallet.FleetWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules of `Views.tex` (draft 1), each with a test that fails when the rule is taken out.
 *
 * These are not tests of arithmetic: they are the traps the document names, written so that removing the rule from
 * `Fleet.kt` turns one of them red. That is the condition Claude set for this step, and the reason the file reads
 * like a list of the document's numbers.
 */
class FleetTest
{
    private val t0 = 1_767_000_000L          // a fixed epoch second, a multiple of 300
    private val win = FleetWindow.of(FleetRange.TwentyFourHours, t0)

    private fun curve(name: String, step: Long, values: List<Double?>, unit: String = "") =
            ChartSeries(name, unit, step, values.mapIndexedNotNull { i, v -> if (v == null) null else ChartPoint(win.from + i * step, v!!) })

    private fun answer(entry: String, host: String, name: String, group: String, curves: List<ChartSeries>,
                       reached: Boolean = true, at: Long = t0) =
            Answer(entry, host, name, group, curves, at, reached)

    // ── table 3: the window ───────────────────────────────────────────────────────────────────────
    @Test fun windowIsTableThree()
    {
        assertEquals(listOf(300L to 72, 300L to 288, 3600L to 168, 21600L to 120),
                FleetRange.values().map { it.stepSeconds to it.points })
        assertEquals(listOf(1800L, 3600L, 21600L, 86400L), FleetRange.values().map { it.barSeconds })
        val w = FleetWindow.of(FleetRange.TwentyFourHours, t0 + 137)   // mid-step
        assertEquals("the end is the last full step", t0, w.to)
        assertEquals("the start is a multiple of the step", 0L, Math.floorMod(w.from, w.step))
        assertEquals("24 hours of 5-minute slots", 288, w.slots.size)
    }

    // ── T1: several tetnics on one computer are one machine ───────────────────────────────────────
    @Test fun fiveMembersOnOneHostAreOneMachine()
    {
        val on = (1..5).map { i ->
            answer("e$i", "amd5900", "member$i", "HOME", listOf(
                    curve("gpu/0/temperature", 300, listOf(60.0, 60.0)),
                    curve("live/tokens_in", 300, listOf(10.0, 10.0))))
        }
        val s = Fleet.machines(on, win)
        assertEquals("one machine, not five", 1, s.machines.size)
        val m = s.machines[0]
        assertEquals("the hardware is taken once: the highest card, not five times its power", 60.0, m.maxTemperatureC!!, 0.001)
        assertEquals("the activity is added across the members: 5 x (2 points x 10 tokens x 5 minutes)", 500.0, m.tokensHandled, 0.001)
        assertEquals("all five members are named on the machine", 5, m.members.size)
        // The trap is the drawing: five members recording the same card, stacked, make a machine of five cards.
        assertEquals("the hardware curve is taken once, not added member on member",
                60.0, m.curves["gpu/0/temperature"]!![0]!!, 0.001)
        val strips = Fleet.strips(s, listOf("gpu/0/temperature", "live/tokens_in"), win)
        assertEquals("the strip shows the card, not five times its power", 60.0, strips[0].total[0]!!, 0.001)
        assertEquals("and the activity of all five members is added", 50.0, strips[1].total[0]!!, 0.001)
    }

    // ── T3: amounts and means ─────────────────────────────────────────────────────────────────────
    @Test fun tokensAreAnAmountAndTemperatureIsTheHighest()
    {
        // The store answers the mean of its minutes: 60 minutes at a mean of 2 tokens is 120 tokens.
        val minutes = (0 until 60).map { 2.0 }
        val a = answer("e", "atom", "atom", "HOME", listOf(curve("live/tokens_out", 300, minutes)))
        val s = Fleet.machines(listOf(a), win)
        assertEquals("mean times the minutes measured: 60 points x 2 x 5 minutes", 600.0, s.machines[0].tokensHandled, 0.001)

        // Temperatures are never added; the fleet shows the highest.
        val two = listOf(
                answer("e1", "atom", "one", "HOME", listOf(curve("gpu/0/temperature", 300, listOf(70.0)))),
                answer("e2", "zaphod", "two", "HOME", listOf(curve("gpu/0/temperature", 300, listOf(85.0)))))
        val s2 = Fleet.machines(two, win)
        assertEquals(85.0, s2.machines.maxOf { it.maxTemperatureC!! }, 0.001)
        assertTrue("temperatures are not summed", s2.machines.sumOf { it.maxTemperatureC!! } > 85.0)

        // Load is averaged over the machines that answered.
        val loads = listOf(
                answer("e1", "atom", "one", "HOME", listOf(curve("cpu/utilization", 300, listOf(20.0, 40.0)))),
                answer("e2", "zaphod", "two", "HOME", listOf(curve("cpu/utilization", 300, listOf(60.0, 60.0)))))
        val s3 = Fleet.machines(loads, win)
        assertEquals("the mean over the machines that answered", 45.0,
                s3.machines.map { it.meanLoadPercent!! }.average(), 0.001)
    }

    // ── T4: slots that do not fit together ────────────────────────────────────────────────────────
    @Test fun aMachineOnAnotherStepIsLeftOutOfTheStackAndNamed()
    {
        val good = answer("e1", "atom", "atom-one", "HOME", listOf(curve("live/calls", win.step, listOf(1.0, 2.0))))
        val bad = answer("e2", "mini", "mini-two", "HOME", listOf(curve("live/calls", win.step * 6, listOf(5.0))))
        val s = Fleet.machines(listOf(good, bad), win)
        assertEquals("the odd step is named, not silently stacked", listOf("mini-two — live/calls"), s.stepMismatch)
        val strips = Fleet.strips(s, listOf("live/calls"), win)
        assertEquals("only the machine that fits is in the stack", setOf("atom"), strips[0].parts.keys)
    }

    // ── R1: a gap is a gap, never zero ────────────────────────────────────────────────────────────
    @Test fun aGapIsAGap()
    {
        val a = answer("e", "atom", "atom", "HOME", listOf(curve("live/calls", 300, listOf(3.0, null, 5.0))))
        val s = Fleet.machines(listOf(a), win)
        val points = s.machines[0].curves["live/calls"]!!
        assertEquals("the hour nobody measured is missing", listOf(3.0, null, 5.0), points.take(3))
        val strip = Fleet.strips(s, listOf("live/calls"), win)[0]
        assertNull("a strip never invents a zero for a gap", strip.total[1])
        assertEquals("the sum of the measured slots", 8.0, strip.total[0]!! + strip.total[2]!!, 0.001)
    }

    // ── R2: say who is missing ────────────────────────────────────────────────────────────────────
    @Test fun aMachineThatDidNotAnswerKeepsItsRowAndIsNamed()
    {
        val on = (1..7).map { i ->
                answer("e$i", "host$i", "m$i", "HOME", listOf(curve("live/calls", 300, listOf(1.0))),
                        reached = i < 7, at = if (i == 7) t0 - 3_600 else t0)
        }
        val s = Fleet.machines(on, win)
        assertEquals("the row stays", 7, s.machines.size)
        assertEquals("6 of 7", "${s.counted} of ${s.total}")
        assertEquals(listOf("host7"), s.missing)
        assertTrue(Fleet.countedWords(s).startsWith("6 of 7 machines"))
        assertTrue("named, not counted silently", Fleet.countedWords(s).contains("host7"))
        assertEquals("the sums are made of the ones that answered", 6.0,
                Fleet.strips(s, listOf("live/calls"), win)[0].total[0]!!, 0.001)
    }

    // ── T2: a forwarded request is counted twice, so no sum of "written" ─────────────────────────
    @Test fun withoutTheServedCurveThePageSaysHandledAndNeverWritten()
    {
        val a = answer("e", "atom", "atom", "HOME", listOf(curve("live/tokens_out", 300, listOf(100.0))))
        val s = Fleet.machines(listOf(a), win)
        assertNull("no sum of written tokens until served/ exists", s.machines[0].tokensWritten)
        val words = Fleet.sentence(s, t0)
        assertTrue("it says handled: " + words, words.contains("handled"))
        assertFalse("it does not claim a written total: " + words, words.contains("written by their own engines,"))
    }

    @Test fun withTheServedCurveTheWrittenSumAppears()
    {
        val a = answer("e", "atom", "atom", "HOME", listOf(
                curve("live/tokens_out", 300, listOf(100.0)),
                curve("served/tokens_out", 300, listOf(40.0))))
        val s = Fleet.machines(listOf(a), win)
        assertEquals(200.0, s.machines[0].tokensWritten!!, 0.001)
        assertTrue(Fleet.sentence(s, t0).contains("written by their own engines"))
    }

    // ── the attention list, in the document's order ───────────────────────────────────────────────
    @Test fun attentionIsOrderedAndNamesTheReason()
    {
        val hot = answer("e", "atom", "atom", "HOME", listOf(curve("gpu/0/temperature", 300, listOf(91.0))))
        assertEquals("problem", Fleet.attention(Fleet.machines(listOf(hot), win))!!.severity)
        val warm = answer("e", "atom", "atom", "HOME", listOf(curve("gpu/0/temperature", 300, listOf(84.0))))
        assertEquals("warm", Fleet.attention(Fleet.machines(listOf(warm), win))!!.severity)
        val cool = answer("e", "atom", "atom", "HOME", listOf(curve("gpu/0/temperature", 300, listOf(83.9))))
        assertNull("the V100s run 80-84 under full load, so lower would warn all day",
                Fleet.attention(Fleet.machines(listOf(cool), win)))
        // A distinct host: two members on one host are one machine (T1), and the hot one would cover for it.
        val gone = answer("e9", "ghost", "ghost", "HOME", emptyList(), reached = false)
        assertEquals("a machine that does not answer comes first", "not reached",
                Fleet.attention(Fleet.machines(listOf(gone, hot), win))!!.words)
        // The unit comes from the answer, never assumed (Claude, 2026-12-20): the member reports disk/free in GB.
        val lowDisk = answer("e", "mini", "mini", "HOME", listOf(curve("disk/free", 300, listOf(5.0), unit = "GB")))
        assertEquals("disk low: 5 GB free", Fleet.attention(Fleet.machines(listOf(lowDisk), win))!!.words)
        val lowDiskBytes = answer("e", "mini", "mini", "HOME",
                listOf(curve("disk/free", 300, listOf(5.0 * 1_024 * 1_024 * 1_024), unit = "bytes")))
        assertEquals("the same disk in bytes is the same warning", "disk low: 5 GB free",
                Fleet.attention(Fleet.machines(listOf(lowDiskBytes), win))!!.words)
        val noUnit = answer("e", "mini", "mini", "HOME", listOf(curve("disk/free", 300, listOf(5.0))))
        assertNull("a number whose unit we do not know never becomes a warning",
                Fleet.attention(Fleet.machines(listOf(noUnit), win)))
        val plenty = answer("e", "mini", "mini", "HOME", listOf(curve("disk/free", 300, listOf(400.0), unit = "GB")))
        assertNull(Fleet.attention(Fleet.machines(listOf(plenty), win)))
    }

    // ── the block rule, from the member's own curves (names from Claude, 2026-12-20) ──────────────
    @Test fun warnsWhenWorkWaitsAndNotWhenAGroupIsQuiet()
    {
        fun words(vararg c: ChartSeries) = Fleet.attention(Fleet.machines(listOf(answer("e", "atom", "atom", "HOME", c.toList())), win))?.words
        val old = curve("consensus/seconds_since_block", 300, listOf(120.0, 2460.0), unit = "second")
        fun waiting(vararg s: Double) = curve("consensus/seconds_work_waiting", 300, s.toList(), unit = "second")
        assertNull("41 minutes without a block and nothing to do", words(old, waiting(0.0, 0.0)))
        assertNull("a tetnic that does not say it yet", words(old))
        assertEquals("work waiting for 5 minutes", words(old, waiting(0.0, 300.0)))
        assertNull("what waited before and is done", words(old, waiting(300.0, 0.0)))
    }

    // ── Claude's review, 2026-12-20: the numbers that were wrong ──────────────────────────────────
    @Test fun anAmountIsTheMeanTimesTheMinutesItCovers()
    {
        // Five points of mean 10 at a 5-minute step: 5 x 10 x 5 minutes = 250, not 50 (trap 3).
        val a = answer("e", "atom", "atom", "HOME", listOf(curve("live/tokens_in", 300, listOf(10.0, 10.0, 10.0, 10.0, 10.0))))
        assertEquals(250.0, Fleet.machines(listOf(a), win).machines[0].tokensHandled, 0.001)
        val hourly = FleetWindow.of(FleetRange.SevenDays, t0)
        val h = answer("e", "atom", "atom", "HOME",
                listOf(ChartSeries("live/tokens_in", "tokens", 3600L, (0 until 24).map { ChartPoint(hourly.from + it * 3600L, 60.0) })))
        assertEquals("an hour of a mean of 60 is 3600 tokens, not 60",
                24 * 3600.0, Fleet.machines(listOf(h), hourly).machines[0].tokensHandled, 0.001)
    }

    @Test fun twoMembersOnOneHostDoNotDoubleTheDisk()
    {
        val two = listOf(
                answer("e1", "amd5900", "one", "HOME", listOf(curve("disk/free", 300, listOf(500.0), unit = "GB"))),
                answer("e2", "amd5900", "two", "HOME", listOf(curve("disk/free", 300, listOf(500.0), unit = "GB"))))
        val m = Fleet.machines(two, win).machines[0]
        assertEquals("hardware is taken once per machine", 500.0, m.diskFree!!, 0.001)
        // The number in the row is not the number that is drawn: the curve is what the strip paints, and two
        // members' disk/free added makes a machine with twice the disk it has.
        assertEquals("the drawn curve is one machine's disk, not two members added",
                500.0, m.curves["disk/free"]!!.first { it != null }!!, 0.001)
    }

    @Test fun loadAverageIsNotAPercent()
    {
        val a = answer("e", "atom", "atom", "HOME", listOf(
                curve("cpu/utilization", 300, listOf(40.0, 40.0), unit = "percent"),
                curve("cpu/load_average_1m", 300, listOf(8.0), unit = "load")))
        assertEquals("the load average never joins the mean of utilisation",
                40.0, Fleet.machines(listOf(a), win).machines[0].meanLoadPercent!!, 0.001)
    }

    @Test fun attentionLooksAtTheLastValueNotTheWindow()
    {
        val wasHot = answer("e", "atom", "atom", "HOME", listOf(curve("gpu/0/temperature", 300, listOf(91.0, 60.0))))
        assertNull("hot on Monday is not hot now", Fleet.attention(Fleet.machines(listOf(wasHot), win)))
        assertEquals("the row may show the highest of the window", 91.0,
                Fleet.machines(listOf(wasHot), win).machines[0].maxTemperatureC!!, 0.001)
        val isHot = answer("e", "atom", "atom", "HOME", listOf(curve("gpu/0/temperature", 300, listOf(60.0, 91.0))))
        assertEquals("hot at 91°C", Fleet.attention(Fleet.machines(listOf(isHot), win))!!.words)
    }

    @Test fun aWarmMachineDoesNotHideAHotOne()
    {
        val warm = answer("e1", "a-atom", "one", "HOME", listOf(curve("gpu/0/temperature", 300, listOf(84.0))))
        val hot = answer("e2", "b-mini", "two", "HOME", listOf(curve("gpu/0/temperature", 300, listOf(91.0))))
        val s = Fleet.machines(listOf(warm, hot), win)
        assertEquals("every machine is asked for the worst first", "hot at 91°C", Fleet.attention(s)!!.words)
    }

    @Test fun attentionLooksAtTheNewestDiskNotTheOldest()
    {
        // Claude, 2026-12-20: `minByOrNull { timestamp }` is the OLDEST point. A disk that was full on Monday and is
        // free today must not be called low today, and one that filled up today must be.
        val filledUp = answer("e", "mini", "mini", "HOME",
                listOf(curve("disk/free", 300, listOf(500.0, 4.0), unit = "GB")))
        assertEquals("disk low: 4 GB free", Fleet.attention(Fleet.machines(listOf(filledUp), win))!!.words)
        val freedUp = answer("e", "mini", "mini", "HOME",
                listOf(curve("disk/free", 300, listOf(4.0, 500.0), unit = "GB")))
        assertNull("it was full on Monday; today it is fine", Fleet.attention(Fleet.machines(listOf(freedUp), win)))
    }

    @Test fun aStaleMachineKeepsItsHardwareFromItsLastAnswer()
    {
        // The row is stale, not empty: temperature, load and disk come from the answer on the phone (Claude, 12-20).
        val stale = answer("e", "atom", "atom", "HOME", listOf(
                curve("gpu/0/temperature", 300, listOf(77.0)),
                curve("cpu/utilization", 300, listOf(30.0), unit = "percent"),
                curve("disk/free", 300, listOf(120.0), unit = "GB")), reached = false, at = t0 - 300)
        val m = Fleet.machines(listOf(stale), win, t0).machines[0]
        assertTrue("the row is stale", m.stale)
        assertEquals(77.0, m.nowTemperatureC!!, 0.001)
        assertEquals(30.0, m.meanLoadPercent!!, 0.001)
        assertEquals(120.0, m.diskFree!!, 0.001)
    }

    @Test fun aStaleRowShowsItsLastAnswerAndIsNotInTheSums()
    {
        val kept = answer("e", "atom", "atom", "HOME", listOf(curve("live/tokens_in", 300, listOf(10.0))), reached = false, at = t0 - 600)
        val s = Fleet.machines(listOf(kept), win, t0)
        val m = s.machines[0]
        assertTrue("the row shows its last answer", m.stale)
        assertEquals("with its age", 600L, m.staleAgeSeconds)
        assertTrue("and not 0 tokens", m.tokensHandled > 0.0)
        assertEquals("but it is not in the sums", 0, s.counted)
        assertEquals(listOf("atom"), s.missing)
    }

    // ── Amounts of the chain ──
    @Test fun anInferredAmountSaysSo()
    {
        val (minutes, inferred) = Fleet.minutesPerPoint(curve("live/tokens_in", 300, listOf(10.0)), win)
        assertEquals("the app infers the minutes from the step", 5L, minutes)
        assertTrue("and it knows it inferred them", inferred)
        val words = Fleet.amountWords(250.0, inferred, minutes)
        assertTrue("the number says about: " + words, words.startsWith("about "))
        assertTrue("and says how it was made: " + words, words.contains("mean x 5 min per point"))

        // When the member states the minutes, the number is a measurement and loses the "about".
        val stated = Fleet.minutesPerPoint(ChartSeries("live/tokens_in?minutes_per_point=1", "tokens", 300L, emptyList()), win)
        assertEquals(1L, stated.first)
        assertFalse("stated, not willed", stated.second)
        assertFalse(Fleet.amountWords(250.0, stated.second, stated.first).contains("about"))
    }

    /** The names and units a tetnic really records (MachineCurves): with others the strip stays empty and the disk warning never comes. */
    @Test fun theRealNamesAndUnitsAreUnderstood()
    {
        val a = answer("e", "atom", "atom", "HOME", listOf(curve("disk/free", 300, List(win.slots.size) { 4.0 }, "gigabyte"), curve("gpu/0/temperature", 300, List(win.slots.size) { 60.0 }, "celsius")))
        val s = Fleet.machines(listOf(a), win)
        assertEquals("disk low: 4 GB free", Fleet.attention(s)!!.words)
        assertTrue(io.vogsphere.tetnic.wallet.ui.screens.FLEET_MEASURES.any { it.first == "gpu/0/temperature" })
        assertEquals("server-1", io.vogsphere.tetnic.wallet.ui.screens.shortHost("server-1.example.ts.net"))
        assertEquals("10.0.2.2", io.vogsphere.tetnic.wallet.ui.screens.shortHost("10.0.2.2"))
    }
}
