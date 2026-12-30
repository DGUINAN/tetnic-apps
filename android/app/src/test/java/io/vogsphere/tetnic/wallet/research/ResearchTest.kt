package io.vogsphere.tetnic.wallet.research

import org.junit.Assert.assertEquals
import org.junit.Test

/** The rules the page is made of: a check that was not made says "not checked", and a gap is never a zero. */
class ResearchTest
{
    private val decisions = """
      {"decisions":[
        {"kind":"memory","what":"The group's first memory","by":"prax@tetnic","block":41,"id":"mem-1","open":false,"whenUtc":"2026-12-20T06:00:00Z"},
        {"kind":"devkey","what":"A developer key","by":"marvin@tetnic","block":42,"id":"dk-1","open":false,"whenUtc":"2026-12-20T06:10:00Z"},
        {"kind":"memory","what":"","by":"","block":43,"id":"mem-2","open":true,"whenUtc":"2026-12-20T06:20:00Z"}]}"""

    @Test fun theListIsTheTetnicSayingIt()
    {
        val all = ResearchWire.decisions(decisions)
        assertEquals(3, all.size)
        assertEquals("The group's first memory", all[0].title)
        assertEquals("A proposal, not decided yet", all[2].title)
        assertEquals("memories only on the memory page", 2, ResearchWire.shown(all, memoriesOnly = true).size)
        assertEquals("everything on the consensus page", 3, ResearchWire.shown(all, memoriesOnly = false).size)
    }

    @Test fun aSignatureThatWasNotCheckedSaysSo()
    {
        val checked = ResearchWire.block("""{"epoch":44,"signature":{"members":5,"signers":[0,1,2],"consensus":3,"verified":true}}""")
        assertEquals("checked", checked.signaturesWords())
        assertEquals("3 of 5 signed, 3 needed", checked.quorumWords())
        val notChecked = ResearchWire.block("""{"epoch":44,"signature":{"members":5,"signers":[0]}}""")
        assertEquals("not checked", notChecked.signaturesWords())
        val wrong = ResearchWire.block("""{"epoch":44,"signature":{"members":5,"signers":[0],"verified":false}}""")
        assertEquals("wrong", wrong.signaturesWords())
        assertEquals("no signature at all is not zero signers", "not counted",
                ResearchWire.block("""{"epoch":44}""").quorumWords())
    }

    @Test fun theFourStepsCarryTheNumbersOfThisOne()
    {
        val proof = ResearchWire.block("""{"epoch":44,"signature":{"members":5,"signers":[0,1,2],"consensus":3,"verified":true}}""")
        val proposed = ResearchWire.decisions(decisions)[0]
        val steps = proof.steps(proposed, decided = true)
        assertEquals(listOf("Proposed", "Checked", "Quorum", "Decided"), steps.map { it.name })
        assertEquals("in block 41", steps[0].detail)
        assertEquals("by each member for itself", steps[1].detail)
        assertEquals("3 of 5 signed, 3 needed", steps[2].detail)
        assertEquals("in block 44", steps[3].detail)
        // An open proposal: nothing is lit, and the page says "not reached yet" rather than a zero.
        val open = proof.steps(null, decided = false)
        assertEquals("not reached yet", open[2].detail)
        assertEquals(listOf(false, false, false, false), open.map { it.reached })
    }

    @Test fun theMemoryBlocksAreAbsentNotZero()
    {
        val (proposed, decided) = ResearchWire.memoryPlace("""{"proposed":{"epoch":41,"id":"mem-1"},"decided":{"epoch":44,"ordinal":2,"id":"mem-1"}}""")
        assertEquals(41L, proposed?.block)
        assertEquals(44L, decided?.block)
        val onlyProposed = ResearchWire.memoryPlace("""{"proposed":{"epoch":41,"id":"mem-1"},"next":40}""")
        assertEquals("proposed and not decided is not a zero", 41L, onlyProposed.first?.block)
        assertEquals(null, onlyProposed.second)
        assertEquals(null to null, ResearchWire.memoryPlace("not json"))
    }

    @Test fun theEmptyListSaysWhatToDo()
    {
        assertEquals("The group has no blockchain memory yet. An administrator puts one there, or an agent with an administrator key.",
                ResearchWire.emptyWords(memoriesOnly = true))
        assertEquals("The group has decided nothing yet.", ResearchWire.emptyWords(memoriesOnly = false))
        assertEquals("Make an access token first: this is for those who hold a key of the group.", ResearchWire.NEEDS_KEY)
    }

    // Claude's sentence, the tetnic, taken word for word.
    @Test fun theConsensusSaysTheGoalAcrossModels()
    {
        val c = ResearchWords.CONSENSUS
        assertEquals(true, c.startsWith("Cryptographically mediated AI consensus."))
        assertEquals(true, c.contains("Byzantine guarantees across models"))
        assertEquals(true, c.endsWith("non-repudiable, mathematically verifiable and machine actionable."))
    }

    @Test fun thePreviewSaysTheRuleWeBuildTo()
    {
        val words = ResearchWords.PREVIEW
        assertEquals(true, words.startsWith("The rule we build to: no record gets onto the chain without consensus"))
        assertEquals(true, words.contains("a signed rendering from its own onboard model"))
        assertEquals(true, words.endsWith("The rendering of each model comes next."))
    }
}
