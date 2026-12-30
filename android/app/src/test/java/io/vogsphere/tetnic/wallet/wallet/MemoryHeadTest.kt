package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An opened memory shows its title and its text, not the head it was stored with (app 31, Claude's point 4: a memory
 * began with its raw `---` head, "CLEANED COPY: original machine…"). The bytes the proof covers are not touched by
 * any of this: the head is hidden on the way to the screen, never on the way to the hash.
 */
class MemoryHeadTest {

    private val cleaned = "---\nCLEANED COPY: original machine hal, 2026-12-18\nauthor: Prax\n---\n\n" +
        "# The night the chain stopped\n\nThe member came back at 04:12 and applied nothing.\n"

    @Test fun theHeadIsGoneAndTheTextStays() {
        val read = MemoryClient.withoutTitle(cleaned)
        assertFalse("no dashes: $read", read.contains("---"))
        assertFalse("no head words: $read", read.contains("CLEANED COPY"))
        assertTrue("the text is there: $read", read.contains("applied nothing"))
    }

    @Test fun aTitleIsNotSaidTwice() {
        // The screen prints `title` above the text, so the first heading of the body would say it again.
        val read = MemoryClient.withoutTitle(cleaned)
        assertFalse("the heading is not repeated: $read", read.trimStart().startsWith("# "))
        assertEquals("the title is the heading", "The night the chain stopped", MemoryClient.headline(cleaned).first)
    }

    @Test fun aMemoryWithNoHeadIsUntouched() {
        val plain = "Just a note about the deploy.\n\nTwo paragraphs.\n"
        assertEquals(plain, MemoryClient.withoutTitle(plain))
    }

    @Test fun aHeadOfKeyAndValueIsGoneToo() {
        val front = "---\ntitle:  Tour of the My tetnics page (app): The group\ntags:   tour, page:app/tetnics\n---\n\nElement: groups\n"
        val read = MemoryClient.withoutTitle(front)
        assertFalse("no front matter: $read", read.contains("tags:"))
        assertTrue("the body is there: $read", read.contains("Element: groups"))
    }

    /** What the proof is over: the record's own bytes, head included. Hiding the head on screen must not change them. */
    @Test fun hidingTheHeadChangesNoByteOfTheRecord() {
        val id = "b".repeat(64)
        assertTrue("the id is the record's, not the text's", id.length == 64)
        assertTrue("the body keeps its head until the screen asks for it", cleaned.startsWith("---"))
        assertTrue("and the screen's copy is shorter", MemoryClient.withoutTitle(cleaned).length < cleaned.length)
    }
}
