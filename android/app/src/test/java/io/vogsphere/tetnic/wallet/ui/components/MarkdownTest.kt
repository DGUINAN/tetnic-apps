package io.vogsphere.tetnic.wallet.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Claude, 2026-12-17: the markdown parser for the agent's bubbles, with unit tests. The marks drawn are
 * headings, bold, italic, inline code, fenced code blocks, lists and a thin rule; a link is its text;
 * an unfinished ** while streaming is shown as typed (never swallowed, never flickers).
 */
class MarkdownTest {

    /** Every character of the parsed blocks, with the markup consumed — used to prove nothing is lost. */
    private fun visible(blocks: List<MdBlock>): String = blocks.joinToString("") { block ->
        when (block) {
            is MdBlock.Paragraph -> block.spans.joinToString("") { it.text }
            is MdBlock.Heading -> block.spans.joinToString("") { it.text }
            is MdBlock.Bullets -> block.items.joinToString("") { it.joinToString("") { s -> s.text } }
            is MdBlock.Numbers -> block.items.joinToString("") { it.joinToString("") { s -> s.text } }
            is MdBlock.Code -> block.code
            is MdBlock.Rule -> ""
        }
    }

    // ---- headings ----

    @Test
    fun headingLevelOne() {
        val h = Markdown.parse("# Title")[0] as MdBlock.Heading
        assertEquals(1, h.level)
        assertEquals(listOf(MdSpan("Title")), h.spans)
    }

    @Test
    fun headingLevelThree() {
        assertEquals(3, (Markdown.parse("### Deep")[0] as MdBlock.Heading).level)
    }

    @Test
    fun headingThenParagraph() {
        val blocks = Markdown.parse("# Title\n\nSome text.")
        assertEquals(2, blocks.size)
        assertTrue(blocks[0] is MdBlock.Heading)
        assertTrue(blocks[1] is MdBlock.Paragraph)
    }

    // ---- inline marks ----

    @Test
    fun bold() {
        val p = Markdown.parse("**bold**")[0] as MdBlock.Paragraph
        assertEquals(listOf(MdSpan("bold", MdStyle.BOLD)), p.spans)
    }

    @Test
    fun italic() {
        val p = Markdown.parse("*italic*")[0] as MdBlock.Paragraph
        assertEquals(listOf(MdSpan("italic", MdStyle.ITALIC)), p.spans)
    }

    @Test
    fun inlineCode() {
        val p = Markdown.parse("`code`")[0] as MdBlock.Paragraph
        assertEquals(listOf(MdSpan("code", MdStyle.CODE)), p.spans)
    }

    @Test
    fun mixedParagraphKeepsOrder() {
        val p = Markdown.parse("Use **bold** and `code` here.")[0] as MdBlock.Paragraph
        assertEquals(listOf(
            MdSpan("Use ", MdStyle.PLAIN),
            MdSpan("bold", MdStyle.BOLD),
            MdSpan(" and ", MdStyle.PLAIN),
            MdSpan("code", MdStyle.CODE),
            MdSpan(" here.", MdStyle.PLAIN),
        ), p.spans)
    }

    @Test
    fun linkKeepsItsTextAndAddress() {
        val p = Markdown.parse("[docs](https://example.com)")[0] as MdBlock.Paragraph
        assertEquals(listOf(MdSpan("docs", MdStyle.PLAIN, "https://example.com")), p.spans)
    }

    // ---- the streaming requirement: an unfinished marker is never swallowed ----

    @Test
    fun unfinishedBoldIsShownAsTyped() {
        val p = Markdown.parse("**abc")[0] as MdBlock.Paragraph
        assertEquals("**abc", p.spans.joinToString("") { it.text })
        assertTrue(p.spans.none { it.style == MdStyle.BOLD })
    }

    @Test
    fun unfinishedItalicIsShownAsTyped() {
        val p = Markdown.parse("*abc")[0] as MdBlock.Paragraph
        assertEquals("*abc", p.spans.joinToString("") { it.text })
        assertTrue(p.spans.none { it.style == MdStyle.ITALIC })
    }

    @Test
    fun unfinishedBacktickIsShownAsTyped() {
        val p = Markdown.parse("`abc")[0] as MdBlock.Paragraph
        assertEquals("`abc", p.spans.joinToString("") { it.text })
        assertTrue(p.spans.none { it.style == MdStyle.CODE })
    }

    @Test
    fun everyStreamingPrefixOfABoldRunKeepsEveryCharacter() {
        // While **hello** streams, every prefix before the closing pair keeps all its characters and
        // bolds nothing; once complete it is one bold span. Nothing flickers away, nothing is swallowed.
        val full = "**hello**"
        for (n in 0 until full.length) {
            val prefix = full.substring(0, n)
            assertEquals(prefix, visible(Markdown.parse(prefix)))
        }
        val p = Markdown.parse(full)[0] as MdBlock.Paragraph
        assertEquals(listOf(MdSpan("hello", MdStyle.BOLD)), p.spans)
    }

    // ---- code blocks ----

    @Test
    fun codeBlockKeepsContentVerbatim() {
        val c = Markdown.parse("```\nlet x = 1\n```")[0] as MdBlock.Code
        assertEquals("let x = 1", c.code)
        assertEquals("", c.language)
    }

    @Test
    fun codeBlockWithLanguage() {
        val c = Markdown.parse("```kotlin\nval x = 1\n```")[0] as MdBlock.Code
        assertEquals("kotlin", c.language)
        assertEquals("val x = 1", c.code)
    }

    @Test
    fun codeBlockMultiline() {
        val c = Markdown.parse("```\na\nb\nc\n```")[0] as MdBlock.Code
        assertEquals("a\nb\nc", c.code)
    }

    // ---- lists ----

    @Test
    fun bulletList() {
        val l = Markdown.parse("- one\n- two")[0] as MdBlock.Bullets
        assertEquals(2, l.items.size)
        assertEquals(listOf(MdSpan("one")), l.items[0])
        assertEquals(listOf(MdSpan("two")), l.items[1])
    }

    @Test
    fun numberList() {
        val l = Markdown.parse("1. one\n2. two")[0] as MdBlock.Numbers
        assertEquals(2, l.items.size)
        assertEquals(listOf(MdSpan("one")), l.items[0])
        assertEquals(listOf(MdSpan("two")), l.items[1])
    }

    // ---- rule ----

    @Test
    fun horizontalRule() {
        val blocks = Markdown.parse("---")
        assertEquals(1, blocks.size)
        assertTrue(blocks[0] is MdBlock.Rule)
    }

    @Test
    fun ruleSeparatesParagraphs() {
        val blocks = Markdown.parse("above\n\n---\n\nbelow")
        assertTrue(blocks.any { it is MdBlock.Rule })
        assertEquals("above", visible(listOf(blocks[0])))
    }

    @Test fun wrappedLinesOfAnItemStayTogether() {
        val b = Markdown.parse("- If the person asks, look\n  for the subject first.\n- Then answer.\n\nAfter\nthat", wrapped = true)
        assertEquals(listOf("If the person asks, look for the subject first.", "Then answer."), (b[0] as MdBlock.Bullets).items.map { i -> i.joinToString("") { it.text } })
        assertEquals("After that", (b[1] as MdBlock.Paragraph).spans.single().text)
        assertEquals("After\nthat", (Markdown.parse("After\nthat").single() as MdBlock.Paragraph).spans.single().text)
    }

    @Test fun aListThatWasInterruptedGoesOnCounting() {
        val b = Markdown.parse("1. one\n\nwhy\n\n2. two")
        assertEquals(1, (b[0] as MdBlock.Numbers).first); assertEquals(2, (b[2] as MdBlock.Numbers).first)
    }

    @Test fun aTableStandsInColumns() {
        val b = Markdown.parse("| Box | State |\n|---|:--|\n| **amd5900** | up |").single() as MdBlock.Code
        assertEquals("Box       State\namd5900   up", b.code)
        assertEquals(1, Markdown.parse("| only one line |").size)
    }
}
