package io.vogsphere.tetnic.wallet.ui

import io.vogsphere.tetnic.wallet.ui.components.Markdown
import io.vogsphere.tetnic.wallet.ui.components.MathWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Formulas as readable text (app 31, Claude's point 2). What the model sends on the left; what a person must see on
 * the right. Nothing here needs a renderer: every sign on the right is one character.
 */
class MathWordsTest {

    private fun said(body: String, want: String) = assertEquals("`$body`", want, MathWords.toWords(body))

    @Test fun greekAndPowers() {
        said("\\alpha^2 + \\beta^2", "α² + β²")
        said("x^2", "x²")
        said("x^{10}", "x¹⁰")
        said("a_i + a_j", "aᵢ + aⱼ")
        said("2^{n}", "2ⁿ")
    }

    @Test fun fractionsAndRoots() {
        said("\\frac{a}{b}", "(a)/(b)")
        said("E = mc^2", "E = mc²")
        said("\\sqrt{x+1}", "√(x+1)")
        said("\\sqrt[3]{8}", "3-root of (8)")
        said("\\frac{1}{2}\\pi r^2", "(1)/(2) π r²")
    }

    @Test fun signs() {
        said("a \\le b \\leq c", "a ≤ b ≤ c")
        said("x \\ne 0", "x ≠ 0")
        said("A \\cup B", "A ∪ B")
        said("n \\in \\mathbb{N}", "n ∈ ℕ")
        said("v \\to \\infty", "v → ∞")
        said("3 \\times 4 = 12", "3 × 4 = 12")
    }

    @Test fun wordsAndFontsSayTheSame() {
        // The space inside `\text{if }` and the one after the command are one space in the answer: a collapsed gap,
        // never a hole in the middle of a sentence.
        said("\\text{if } x > 0", "if x > 0")
        said("\\mathrm{speed}", "speed")
        said("\\frac{d\\theta}{dt}", "(dθ)/(dt)")
    }

    /** A command we do not know stays visible and ugly, rather than being dropped and leaving a wrong formula behind. */
    @Test fun unknownCommandStaysVisible() {
        val s = MathWords.toWords("\\tensorsign{A}")
        assertTrue("visible: $s", s.contains("tensorsign"))
    }

    @Test fun moneyIsNotMath() {
        assertNull("a price is not a formula", MathWords.span("it costs \$5 and \$10 today", 8))
        assertNull("a lone dollar", MathWords.span("cost \$", 4))
        assertEquals(Pair("x", 3), MathWords.span("\$x\$", 0))
        // "$$x + 1$$" is nine characters: the span ends one past the closing pair.
        assertEquals(Pair("x + 1", 9), MathWords.span("\$\$x + 1\$\$", 0))
    }

    /** A price must never lose its sign, also without a space around it. */
    @Test fun pricesKeepTheirSigns() {
        for (t in listOf("Between \$5-\$10 a month.", "Pay \$5/\$10.", "From (\$5) to (\$10).", "\$1,200 or \$3.50"))
            assertEquals(t, MathWords.replace(t))
        assertEquals("It costs \$5.", MathWords.replace("It costs \$5."))
    }

    /** Seen on the phone 2026-12-21: single signs with spaces inside, each formula on its own line. */
    @Test fun aLineOfItsOwnWithSpacesInside() {
        assertEquals("x + (x + 1.00) = 1.10\n2x = 0.10\nx = 0.05.",
            MathWords.replace("\$ x + (x + 1.00) = 1.10 \$\n\$ 2x = 0.10 \$\n\$ x = 0.05 \$."))
        for (t in listOf("\$ 5 or 10 \$", "Pay \$ 5 + \$ 6 today", "\$ 5 + 6 \$ each", "\$ 5"))
            assertEquals(t, MathWords.replace(t))
    }

    @Test fun roundAndSquareBrackets() {
        assertEquals("So x² = 4 and x = 2", MathWords.replace("So \\(x^2 = 4\\) and \\[ x = 2 \\]"))
        assertEquals("C:\\dir and \\(open", MathWords.replace("C:\\dir and \\(open"))
    }

    /** The same through the reader that the chat uses, also inside bold. */
    @Test fun throughTheReader() {
        fun shown(t: String) = Markdown.inline(t).joinToString("") { it.text }
        assertEquals("2x = 0.10", shown("\$ 2x = 0.10 \$"))
        assertEquals("cost x², or \$5", shown("cost **\$x^2\$**, or **\$5**"))
        assertEquals("a \\* b", shown("a \\* b"))
    }

    /** A command is read to its last letter: an integral is not "element of, t". */
    @Test fun aCommandIsReadWhole() {
        said("\\int f", "∫ f")
        said("\\sum x", "∑ x")
        said("\\inf x", "inf x")
        said("A \\setminus B", "A ∖ B")
        said("\\binom{n}{k}", "(n choose k)")
        assertTrue(MathWords.toWords("\\nexists x").contains("nexists"))
    }

    @Test fun aWholeLineIsReplaced() {
        assertEquals("So x² ≥ 1 always.", MathWords.replace("So \$x^2 \\ge 1\$ always."))
        assertEquals("Money: \$5 and \$10.", MathWords.replace("Money: \$5 and \$10."))
    }

    /** Nothing in a converted formula is a LaTeX sign left behind, for everything in the table. */
    @Test fun noBackslashSurvivesTheTable() {
        for ((cmd, _) in listOf("\\times" to "", "\\le" to "", "\\alpha" to "", "\\in" to "", "\\to" to "")) {
            val out = MathWords.toWords("q $cmd 1")
            assertTrue("$cmd left a backslash in: $out", !out.contains('\\'))
        }
    }
}
