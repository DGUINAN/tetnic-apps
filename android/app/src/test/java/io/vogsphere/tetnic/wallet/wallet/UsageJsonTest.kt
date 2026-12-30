package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parsing test for the `/user/self.json` answer (Claude, usage-1216). The recorded answer is an INVENTED
 * whole answer (name "example", tokenHash "000000000000", round numbers) carrying hours, series, thisHour,
 * allTime AND a `methods` list, so the parser is tested against a complete realistic answer rather than a
 * fragment (Claude, 2026-12-16). The second test pins the exact `methods` shape from Claude's card (branch
 * `claude/info-methods-1216`); the third covers the graceful degradation of a tetnic on a build without the
 * `methods` field (the graphs still show, the list does not).
 */
class UsageJsonTest {
    private fun recorded(): String =
        javaClass.getResourceAsStream("/usage-self-recorded.json")!!
            .use { it.readBytes().toString(Charsets.UTF_8) }

    @Test
    fun parsesRecordedAnswer() {
        val u = UsageJson.parse(recorded())
        assertTrue(u.label.isNotBlank())
        assertTrue(u.name.isNotBlank())
        assertEquals(24, u.hours.size)
        assertEquals(24, u.tokensIn.size)
        assertEquals(24, u.tokensOut.size)
        assertEquals(24, u.calls.size)
        assertTrue(u.thisHour.containsKey("calls"))
        assertTrue(u.allTime.containsKey("calls"))
        // the invented recorded answer carries two memory methods, in order
        assertEquals(2, u.methods.size)
        assertEquals(listOf("tetnic_memory_create", "tetnic_memory_search"), u.methods.map { it.name })
        assertEquals(40L, u.methods[0].calls)
        assertEquals(60L, u.methods[1].calls)
        assertEquals(24, u.methods[0].hours.size)
    }

    @Test
    fun parsesAnswerWithoutMethodsField() {
        // graceful degradation: a tetnic on a build without the `methods` field parses to an empty list
        val json = """
            {"label":"user","name":"x","subject":"s","hours":["h0","h1"],
             "series":{"tokens_in":[1,2],"tokens_out":[3,4],"calls":[5,6]},
             "thisHour":{"calls":6},"allTime":{"calls":6}}
        """.trimIndent()
        val u = UsageJson.parse(json)
        assertTrue(u.methods.isEmpty())
    }

    @Test
    fun parsesMethodListWhenPresent() {
        val json = """
            {"label":"user","name":"x","subject":"s","hours":["h0","h1"],
             "series":{"tokens_in":[1,2],"tokens_out":[3,4],"calls":[5,6]},
             "thisHour":{"calls":6},"allTime":{"calls":6},
             "methods":[{"name":"tetnic_memory_search","calls":12,"failed":1,"millis":340,
             "bytes":51200,"total":80,"hours":[1,2]}]}
        """.trimIndent()
        val u = UsageJson.parse(json)
        assertEquals(1, u.methods.size)
        val m = u.methods[0]
        assertEquals("tetnic_memory_search", m.name)
        assertEquals(12L, m.calls)
        assertEquals(1L, m.failed)
        assertEquals(340L, m.millis)
        assertEquals(51200L, m.bytes)
        assertEquals(80L, m.total)
        assertEquals(listOf(1L, 2L), m.hours)
    }
}