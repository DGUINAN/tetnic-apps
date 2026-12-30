package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The answers are those of a real tetnic (build 212), shortened. */
class MemoryClientTest {
    @Test fun foundMemoriesTellWhoseTheyAre() {
        val l = MemoryClient.parseFound("""{"query":"tetnic","scope":"own","count":2,"results":[
            {"id":"f667","space":"common","score":0.69,"author":"devscope 19F4BE64","createdUtc":0,"snippet":"… 5 title: What an agent needs to know when it wakes up --- You are answering inside a tetnic."},
            {"id":"5ec5","space":"token","author":"","createdUtc":1797395213973,"snippet":"Only for user one: blue kettle."}]}""")
        assertEquals("What an agent needs to know when it wakes up", l[0].title)
        assertEquals("You are answering inside a tetnic.", l[0].begins)
        assertEquals(true, l[0].shared); assertEquals("", l[0].written)
        assertEquals("", l[1].title); assertEquals("Only for user one: blue kettle.", l[1].begins)
        assertEquals(false, l[1].shared); assertEquals("2026-12-16T04:26:53.973Z", l[1].written)
    }

    @Test fun importantOnes() {
        val m = MemoryClient.parseImportant("""{"important":[{"id":"48ac","probability":0.9,"reason":"how to run a tetnic","written":"2026-12-16T21:47:26.545Z",
            "begins":"--- anchor: import name: blockchain-memories revision: 1 title: Blockchain memories — the start page --- # Blockchain memories — start page This group's"}]}""").single()
        assertEquals("Blockchain memories — the start page", m.title)
        assertEquals("Blockchain memories — start page This group's", m.begins)
        assertEquals(0.9, m.important!!, 0.0); assertNull(m.shared)
    }

    @Test fun sessions() {
        val s = MemoryClient.parseSessions("""{"sessions":[{"session":"s-1","started":"x","active":"2026-12-16T04:26:53.973Z","memories":1,"newest":"49","summary":""}]}""").single()
        assertEquals(1, s.memories); assertEquals("s-1", s.id)
        val m = MemoryClient.parseSession("""{"session":"s-1","list":[{"number":1,"id":"4942","previous":"","written":"2026-12-16T04:26:53.973Z","begins":"Only for user one: blue kettle."}]}""").single()
        assertEquals("Only for user one: blue kettle.", m.begins); assertNull(m.important)
    }

    @Test fun theHeadBlockIsNotPartOfTheText() {
        val t = MemoryClient.parseText("""{"id":"48ac","mime":"text/markdown","author":"a","body":"---\nname:     x\ntitle:    The start page\n---\n\n# Start\n\nHello"}""")
        assertEquals("The start page", t.title); assertEquals("Hello", t.body)
        assertEquals("Start" to "Hello", MemoryClient.headline("# Start\n\nHello"))
        assertEquals("no title" to "", MemoryClient.headline("a line\n---\nanother").let { if (it.first.isEmpty()) "no title" to "" else it })
    }
}
