package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The mapping from the app's saved tetnics to the machines the fleet page asks. T1 (a machine is a host), R6 (each
 * entry keeps its own token) and the administrator rule are decided here, so they are tested here.
 */
class FleetTargetsTest
{
    private fun entry(id: String, url: String, label: String = "key") =
            TetnicEntry(id, url, "root-$id", label, "token-$id")

    @Test fun membersOnOneComputerAreOneMachine()
    {
        val targets = fleetTargets(
                listOf(entry("a", "https://amd5900:40001", "one"), entry("b", "https://amd5900:40002", "two"),
                        entry("c", "https://mini:40001", "three")),
                setOf("a", "b", "c"))
        assertEquals("the host name is the machine", listOf("amd5900", "amd5900", "mini"), targets.map { it.host })
        // The mapping keeps one row per member; grouping into machines is Fleet.machines' job (T1).
        assertEquals("two machines, three members", listOf("amd5900", "mini"), targets.map { it.host }.distinct())
        val summary = io.vogsphere.tetnic.wallet.wallet.Fleet.machines(
                targets.map { io.vogsphere.tetnic.wallet.wallet.Answer(it.entry, it.host, it.name, it.group, emptyList(), 0L, true) },
                io.vogsphere.tetnic.wallet.wallet.FleetWindow.of(io.vogsphere.tetnic.wallet.wallet.FleetRange.SixHours, 1_767_000_000L))
        assertEquals("and the fleet sees two machines, not three", 2, summary.machines.size)
        assertEquals("amd5900 carries both members", 2, summary.machines.first { it.host == "amd5900" }.members.size)
    }

    @Test fun eachEntryIsAskedWithItsOwnToken()
    {
        val targets = fleetTargets(listOf(entry("a", "https://atom:40001"), entry("b", "https://zaphod:40001")), setOf("a"))
        assertEquals("token-a", targets[0].token)
        assertEquals("token-b", targets[1].token)
        assertEquals("only the entry with the right is an administrator's machine",
                listOf(true, false), targets.map { it.admin })
    }

    @Test fun anAddressWithoutAHostIsNotAskedAtAll()
    {
        assertEquals("a broken address cannot name a machine", emptyList<String>(),
                fleetTargets(listOf(entry("a", "not a url")), setOf("a")).map { it.host })
    }

    @Test fun theGroupIsTheChainRootOfTheEntry()
    {
        val targets = fleetTargets(listOf(entry("a", "https://atom:40001")), setOf("a"))
        assertEquals("root-a", targets[0].group)
    }

    @Test fun noTetnicIsLeftOutInSilence()
    {
        val admin = io.vogsphere.tetnic.wallet.wallet.Rights(true); val user = io.vogsphere.tetnic.wallet.wallet.Rights(false, setOf("user"))
        val all = listOf(entry("a", "https://atom:40001"), entry("z", "https://zaphod:40001"), entry("x", "https://server-3:40001"), entry("n", "https://mini:40001"),
                entry("o", "https://nathan:40001").copy(token = ""), entry("q", "https://amd5900:40001"), entry("a2", "https://atom:40001/"))
        val rows = io.vogsphere.tetnic.wallet.data.notAdministered(all, mapOf("a" to admin, "x" to user, "a2" to user), setOf("z"), setOf("n")).associate { it.first.id to it.second.name }
        assertEquals("every one but the machine that is shown, and that one not a second time",
                mapOf("x" to "Ordinary", "z" to "Refused", "n" to "Silent", "o" to "NoKey", "q" to "Asking"), rows)
        assertEquals("an administrator's tetnic that is silent keeps its machine row", emptyList<Any>(),
                io.vogsphere.tetnic.wallet.data.notAdministered(listOf(all[0]), mapOf("a" to admin), emptySet(), setOf("a")))
    }

    @Test fun theFingerReadsTheValue()
    {
        val m = io.vogsphere.tetnic.wallet.ui.components.StripMath
        assertEquals(0, m.slotAt(-5f, 100f, 10)); assertEquals(9, m.slotAt(100f, 100f, 10)); assertEquals(5, m.slotAt(55f, 100f, 10)); assertEquals(null, m.slotAt(5f, 100f, 0))
        val parts = mapOf("a" to listOf(1.0, null), "b" to listOf(3.0, null))
        assertEquals("activity is added", 4.0, m.valueAt(io.vogsphere.tetnic.wallet.wallet.Strip("live/calls", "", listOf(4.0, null), parts), 0)!!, 0.0)
        assertEquals("a temperature is not", 3.0, m.valueAt(io.vogsphere.tetnic.wallet.wallet.Strip("gpu/0/temperature", "", listOf(4.0, null), parts), 0)!!, 0.0)
        assertEquals("nobody answered", null, m.valueAt(io.vogsphere.tetnic.wallet.wallet.Strip("live/calls", "", listOf(4.0, null), parts), 1))
    }
}
