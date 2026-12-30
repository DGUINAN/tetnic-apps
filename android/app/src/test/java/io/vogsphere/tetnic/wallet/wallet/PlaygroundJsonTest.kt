package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaygroundJsonTest {
    private val listJson = """
        {"lives":[
          {"sessionId":"playground-aaa","sessionNumber":0,"name":"my chat","model":"qwen4-35b","lastActivityUtc":"2026-12-15T00:40:00Z","authority":"ASSIGNED","state":"RUNNING","givenLifeUtc":"2026-12-15T00:30:00Z"},
          {"sessionId":"playground-bbb","sessionNumber":0,"name":"old one","model":"qwen3","lastActivityUtc":"2026-12-14T23:00:00Z","authority":"ASSIGNED","state":"TERMINATED","givenLifeUtc":"2026-12-14T22:00:00Z"}
        ]}
    """.trimIndent()

    @Test
    fun parsesEveryPinnedField() {
        val residents = PlaygroundJson.residents(listJson)
        assertEquals(2, residents.size)
        val a = residents[0]
        assertEquals("playground-aaa", a.sessionId)
        assertEquals(0, a.sessionNumber)
        assertEquals("my chat", a.name)
        assertEquals("qwen4-35b", a.model)
        assertEquals("2026-12-15T00:40:00Z", a.lastActivityUtc)
        assertEquals("ASSIGNED", a.authority)
        assertEquals("RUNNING", a.state)
        assertEquals("2026-12-15T00:30:00Z", a.givenLifeUtc)
    }

    @Test
    fun activeFiltersOutTerminatedRows() {
        val active = PlaygroundJson.active(PlaygroundJson.residents(listJson))
        assertEquals(1, active.size)
        assertEquals("playground-aaa", active[0].sessionId)
    }

    @Test
    fun missingLivesArrayIsEmptyNotACrash() {
        assertEquals(emptyList<PlaygroundResident>(), PlaygroundJson.residents("{}"))
    }

    @Test
    fun parsesParkReceipt() {
        val parked = PlaygroundJson.parked("""{"session":"playground-xyz","model":"qwen4-35b"}""")
        assertEquals("playground-xyz", parked.session)
        assertEquals("qwen4-35b", parked.model)
    }

    @Test
    fun parsesUnparkReceipt() {
        val result = PlaygroundJson.unparked("""{"session":"playground-xyz","state":"TERMINATED"}""")
        assertEquals("playground-xyz", result.session)
        assertEquals("TERMINATED", result.state)
    }
}