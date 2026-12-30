package io.vogsphere.tetnic.wallet.research

import org.junit.Assert.*
import org.junit.Test

/** What the tetnic answers, as the Research page reads it. */
class ResearchAnswersTest {
    private val ask = ResearchClient("http://127.0.0.1:1", "")

    @Test fun theAnswerOfAChatWithTheMindsApart() {
        val q = ask.question("garkbit", listOf(Talk(true, "How many?")), "true")
        val stream = listOf("event: tetnic.deep_thinking", """data: {"id":"dt-7"}""", "", """data: {"choices":[{"delta":{"reasoning_content":"hm"}}]}""", "",
            """data: {"choices":[{"delta":{"content":"Fo"}}]}""", "", """data: {"choices":[{"delta":{"content":"ur."}}]}""", "", "data: [DONE]", """data: {"choices":[{"delta":{"content":"never"}}]}""")
        assertEquals("Four.", q.answer(stream.asSequence()))
        assertEquals("dt-7", q.deepId)
    }

    @Test fun anAnswerWithoutDeepThinkingHasNoName() {
        val q = ask.question("garkbit", emptyList(), "false")
        assertEquals("Yes", q.answer(sequenceOf("""data: {"choices":[{"delta":{"content":"Yes"}}]}""", "", "data: [DONE]")))
        assertNull(q.deepId)
    }

    /** Seen by Prax's tablet pictures, 2026-12-21: the second question made the first answer disappear, and mind 1 wrote "0". */
    @Test fun earlierAnswersStayOnThePage() {
        val one = Talk(true, "first?"); val a1 = Talk(false, "first."); val two = Talk(true, "second?"); val a2 = Talk(false, "second.")
        val minds = listOf(MindView(1), MindView(2))
        val asked = DeepView(talk = listOf(one, a1, two), asking = true, shown = minds)
        assertEquals(listOf(one, a1, two), asked.before()); assertNull(asked.answer())
        val done = asked.copy(talk = listOf(one, a1, two, a2), asking = false)
        assertEquals(listOf(one, a1, two), done.before()); assertEquals(a2, done.answer())
        val plain = DeepView(talk = listOf(one, a1))
        assertEquals(listOf(one, a1), plain.before()); assertNull(plain.answer())
    }

    @Test fun theLeadIsWhatTheOthersDidNotWrite() {
        val q = ResearchClient("http://127.0.0.1:1", "").question("m", emptyList(), "false")
        q.answer(sequenceOf("""data: {"choices":[{"delta":{"content":"Yes"}}]}""", "", """data: {"choices":[],"usage":{"completion_tokens":5,"tetnic_metered":{"completion":700}}}""", "", "data: [DONE]"))
        assertEquals(700L, q.written); assertEquals(34L, leadTokens(q.written, 666)); assertEquals(0L, leadTokens(null, 666)); assertEquals(0L, leadTokens(5, 666))
    }

    @Test fun aBlockNamesWhoSigned() {
        val b = ResearchWire.signed("""{"epoch":41,"signature":{"members":5,"signers":[0,1,3],"consensus":3,"verified":true},"artifacts":[{},{"ess":{"path_reaches_root":true}}]}""", 1)!!
        assertEquals(41L, b.epoch); assertEquals(listOf(0, 1, 3), b.seal!!.signers); assertEquals(3, b.seal!!.needed); assertTrue(b.seal!!.enough); assertEquals(true, b.part)
    }

    @Test fun whatWasNotCheckedIsNotCalledChecked() {
        assertNull(ResearchWire.signed("""{"epoch":41,"signature":{"members":5,"signers":[0],"consensus":3},"artifacts":[{}]}""", 0)!!.part)
        assertNull(ResearchWire.signed("""{"epoch":41}""")!!.seal)
        assertNull(ResearchWire.signed("not json")); assertNull(ResearchWire.signed("""{"error":"no such block"}"""))
    }

    @Test fun whereAMemoryStands() {
        assertEquals(Place(40, 41, 2, "# Backups\nTwo places."), ResearchWire.place("""{"head":60,"decided":{"epoch":41,"ordinal":2},"proposed":{"epoch":40,"ordinal":0,"text":"# Backups\nTwo places."}}"""))
        assertEquals(Place(47, null, null, null), ResearchWire.place("""{"head":60,"decided":null,"proposed":{"epoch":47,"ordinal":0}}"""))
    }

    @Test fun theTitleIsNotSaidTwice() {
        assertEquals("Two places.", ResearchWire.withoutTitle("# Backups\n\nTwo places.", "Backups"))
        assertEquals("Two places.\nMore.", ResearchWire.withoutTitle("Two places.\nMore.", "Backups"))
    }
}
