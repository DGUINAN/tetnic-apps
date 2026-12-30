package io.vogsphere.tetnic.wallet.ui.components

/**
 * Simple formulas as readable text (Claude, app 31, 2026-12-20: "Answers with formulas show raw signs ($$x + 1$$,
 * $x$). Show simple formulas as readable text; no new library without asking me.").
 *
 * <p>No library, because a LaTeX renderer is a dependency on the money screens of an app that holds people's keys,
 * and because the answers we show use a small part of the notation: greek letters, subscripts and superscripts,
 * fractions, roots, and the comparison and set signs. Each of those has a character in Unicode already, so the
 * formula can be *said* rather than drawn: `\alpha^2 + \beta^2` becomes **α² + β²**, `\frac{a}{b}` becomes
 * **(a)/(b)**, `\sqrt{x+1}` becomes **√(x+1)**.
 *
 * <p>What is not in the table is left as it came, minus its braces, so a rare command stays visible and ugly rather
 * than silently wrong. A formula nobody can read is a guess dressed as an answer.
 *
 * <p>Money is not math: "$5 and $10" keeps its signs. See [span] for the rule.
 */
internal object MathWords {

    private const val DOLLAR = '$'
    private const val DISPLAY = "\$\$"

    /**
     * The math span opening at [i] in [s], as its body and the index just after it; null when there is none.
     *
     * `$$…$$` is a display formula, `$…$` an inline one. An inline one must open with a non-space and close with a
     * non-space with no digit after it, and its body must not be plain digits — that is what makes "$5 and $10" money and `$x$` a formula.
     * With spaces inside (`$ 2x = 0.10 $`) it is a formula only when it fills its whole line. `\(…\)` and `\[…\]` are formulas always.
     */
    fun span(s: String, i: Int): Pair<String, Int>?
    {
        if (s[i] == '\\' && i + 1 < s.length && (s[i + 1] == '(' || s[i + 1] == '['))
        {
            val end = s.indexOf(if (s[i + 1] == '(') "\\)" else "\\]", i + 2)
            return if (end < 0) null else Pair(s.substring(i + 2, end), end + 2)
        }
        if (s[i] != DOLLAR) return null
        if (i + 1 < s.length && s[i + 1] == DOLLAR)
        {
            val end = s.indexOf(DISPLAY, i + 2)
            if (end < 0) return null
            return Pair(s.substring(i + 2, end), end + 2)
        }
        var j = i + 1
        if (j < s.length && s[j] == ' ') return wholeLine(s, i)
        if (j >= s.length || s[j] == '\n') return null
        while (j < s.length && s[j] != DOLLAR) { if (s[j] == '\n') return null; j++ }
        if (j >= s.length) return null
        if (s[j - 1] == ' ') return null
        if (j + 1 < s.length && s[j + 1].isDigit()) return null   // "$5-$10": the second sign opens a price, it closes nothing
        val body = s.substring(i + 1, j)
        if (body.isEmpty() || body.all { it.isDigit() || it == '.' || it == ',' }) return null   // money, not math
        return Pair(body, j + 1)
    }

    /** `$ 2x = 0.10 $` alone on its line, a full stop or comma after it allowed; null for anything else, such as "$ 5 or 10 $". */
    private fun wholeLine(s: String, i: Int): Pair<String, Int>?
    {
        if (s.substring(s.lastIndexOf('\n', i) + 1, i).isNotBlank()) return null
        val eol = s.indexOf('\n', i).let { if (it < 0) s.length else it }
        val end = s.indexOf(DOLLAR, i + 1)
        if (end < 0 || end >= eol || s[end - 1] != ' ') return null
        if (s.substring(end + 1, eol).trim() !in setOf("", ".", ",")) return null
        val body = s.substring(i + 1, end)
        if (body.none { it in "=+<>^_\\" }) return null
        return Pair(body, end + 1)
    }

    /** Every formula in this text, said in words. */
    fun replace(s: String): String
    {
        val out = StringBuilder(); var i = 0
        while (i < s.length)
        {
            val m = if (s[i] == DOLLAR || s[i] == '\\') span(s, i) else null
            if (m != null) { out.append(toWords(m.first)); i = m.second; continue }
            out.append(s[i]); i++
        }
        return out.toString()
    }

    /** One formula's body, as text. Order matters: fractions and roots first, so their braces are gone before the
     *  superscript pass reads what is left. */
    fun toWords(body0: String): String
    {
        var s = body0.trim()
        s = s.replace(Regex("\\\\(?:left|right|nonumber|nolimits|displaystyle|textstyle|limits)\\b"), "")
        s = s.replace(Regex("\\\\(?:begin|end)\\{[^}]*\\}"), "")
        s = choose(s)
        s = fractions(s)
        s = roots(s)
        s = sets(s)
        s = accents(s)
        s = scripts(s)
        s = words(s)
        s = symbols(s)
        s = s.replace("\\\\", "").replace("\\", "")
        return s.replace("{", "").replace("}", "").replace(Regex(" {2,}"), " ").trim()
    }

    /** `\frac{a}{b}`, `\dfrac`, `\tfrac` → (a)/(b). Nested braces are counted, not guessed. */
    private fun fractions(s: String): String
    {
        var out = s
        while (true)
        {
            val m = Regex("\\\\[dt]?frac\\s*\\{").find(out) ?: break
            val open = out.indexOf('{', m.range.first)
            val a = brace(out, open) ?: break
            val b = brace(out, a.second + 1) ?: break
            out = out.substring(0, m.range.first) + "(" + out.substring(a.first + 1, a.second) + ")/(" +
                    out.substring(b.first + 1, b.second) + ")" + out.substring(b.second + 1)
        }
        return out
    }

    /** `\binom{n}{k}` → (n choose k). */
    private fun choose(s: String): String
    {
        var out = s
        while (true)
        {
            val m = Regex("\\\\[dt]?binom\\s*\\{").find(out) ?: break
            val a = brace(out, out.indexOf('{', m.range.first)) ?: break
            val b = brace(out, a.second + 1) ?: break
            out = out.substring(0, m.range.first) + "(" + out.substring(a.first + 1, a.second) + " choose " +
                    out.substring(b.first + 1, b.second) + ")" + out.substring(b.second + 1)
        }
        return out
    }

    /** `\sqrt{x}` → √(x), and `\sqrt[3]{x}` → 3-root of (x). */
    private fun roots(s: String): String
    {
        var out = s
        while (true)
        {
            val m = Regex("\\\\sqrt(\\[[^\\]]*\\])?\\s*\\{").find(out) ?: break
            val open = out.indexOf('{', m.range.first)
            val b = brace(out, open) ?: break
            val inner = out.substring(open + 1, b.second)
            val what = m.groupValues[1].removeSurrounding("[", "]")
            out = out.substring(0, m.range.first) +
                    (if (what.isEmpty()) "√($inner)" else "$what-root of ($inner)") + out.substring(b.second + 1)
        }
        return out
    }

    /** `x^{2}` and `x^2`, `x_{i}` and `x_i` — Unicode when it has the letter, written out when it does not. */
    private fun scripts(s: String): String
    {
        val out = StringBuilder(); var i = 0
        while (i < s.length)
        {
            val c = s[i]
            if ((c == '^' || c == '_') && i + 1 < s.length)
            {
                if (s[i + 1] == '{')
                {
                    val b = brace(s, i + 1)
                    if (b != null)
                    {
                        val body = s.substring(b.first + 1, b.second)
                        out.append(if (c == '^') sup(body) ?: "^$body" else sub(body) ?: "_$body")
                        i = b.second + 1; continue
                    }
                }
                val body = s.substring(i + 1, i + 2)
                out.append(if (c == '^') sup(body) ?: "^$body" else sub(body) ?: "_$body")
                i += 2; continue
            }
            out.append(c); i++
        }
        return out.toString()
    }

    private val SUP: Map<Char, Char> = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴', '5' to '⁵', '6' to '⁶',
        '7' to '⁷', '8' to '⁸', '9' to '⁹', '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
        'n' to 'ⁿ', 'i' to 'ⁱ', 'x' to 'ˣ', 'a' to 'ᵃ', 'b' to 'ᵇ', 'c' to 'ᶜ', 'd' to 'ᵈ', 'k' to 'ᵏ',
        'm' to 'ᵐ', 'p' to 'ᵖ', 's' to 'ˢ', 't' to 'ᵗ', 'u' to 'ᵘ', 'v' to 'ᵛ', 'z' to 'ᶻ',
        'A' to 'ᴬ', 'B' to 'ᴮ', 'H' to 'ᴴ', 'L' to 'ᴸ', 'N' to 'ᴺ', 'O' to 'ᴼ', 'R' to 'ᴿ', 'T' to 'ᵀ', 'V' to 'ⱽ')

    private val SUB: Map<Char, Char> = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄', '5' to '₅', '6' to '₆',
        '7' to '₇', '8' to '₈', '9' to '₉', '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
        'a' to 'ₐ', 'e' to 'ₑ', 'h' to 'ₕ', 'i' to 'ᵢ', 'j' to 'ⱼ', 'k' to 'ₖ', 'l' to 'ₗ', 'm' to 'ₘ',
        'n' to 'ₙ', 'o' to 'ₒ', 'p' to 'ₚ', 'r' to 'ᵣ', 's' to 'ₛ', 't' to 'ₜ', 'u' to 'ᵤ', 'v' to 'ᵥ', 'x' to 'ₓ')

    private fun sup(body: String): String? = body.map { SUP[it] ?: return null }.joinToString("")
    private fun sub(body: String): String? = body.map { SUB[it] ?: return null }.joinToString("")

    /** `\hat{x}`, `\bar{x}`, `\vec{x}`, `\tilde{x}` — the mark over the letter, as Unicode. */
    private fun accents(s: String): String = s
        .replace(Regex("\\\\hat\\{(.+?)\\}")) { it.groupValues[1] + "\u0302" }
        .replace(Regex("\\\\bar\\{(.+?)\\}")) { it.groupValues[1] + "\u0304" }
        .replace(Regex("\\\\overline\\{(.+?)\\}")) { it.groupValues[1] + "\u0304" }
        .replace(Regex("\\\\vec\\{(.+?)\\}")) { it.groupValues[1] + "\u20D7" }
        .replace(Regex("\\\\tilde\\{(.+?)\\}")) { it.groupValues[1] + "\u0303" }
        .replace(Regex("\\\\dot\\{(.+?)\\}")) { it.groupValues[1] + "\u0307" }

    /** The number sets have their own letters; the font commands say nothing and go. */
    private fun sets(s: String): String = s
        .replace(Regex("\\\\mathbb\\{R\\}"), "ℝ").replace(Regex("\\\\mathbb\\{N\\}"), "ℕ")
        .replace(Regex("\\\\mathbb\\{Z\\}"), "ℤ").replace(Regex("\\\\mathbb\\{Q\\}"), "ℚ")
        .replace(Regex("\\\\mathbb\\{C\\}"), "ℂ")
        .replace(Regex("\\\\(?:text|mathrm|mathbf|mathit|operatorname|mathcal|mathsf)\\{([^}]*)\\}")) { it.groupValues[1] }

    /** The commands that are words, not signs. */
    private fun words(s: String): String = s
        .replace(Regex("\\\\(log|ln|exp|sin|cos|tan|max|min|sup|inf|lim|det|dim|gcd|deg|arg|mod|Pr)\\b")) { it.groupValues[1] + " " }

    /** Signs and letters. A command is read whole, to its last letter, so `\int` is never `\in` and a t. */
    private fun symbols(s: String): String
    {
        var out = s
        out = COMMAND.replace(out) { TABLE[it.value] ?: it.value }
        // A letter that follows a number or a closing bracket is a new factor, not part of it: "1/2π" reads as
        // 1/(2π), and "(1)/(2) π" does not. One space, and the meaning is the one the formula has.
        out = out.replace(Regex("([)\\d])(?=[α-ωΑ-Ωπ])"), "$1 ")
        return out.replace(Regex("\\\\[,;!: ]"), " ").replace(Regex("\\\\(?:quad|qquad)"), "  ")
    }

    private val COMMAND = Regex("\\\\[A-Za-z]+")

    private val TABLE: Map<String, String> = mapOf(
        "\\infty" to "∞", "\\alpha" to "α", "\\beta" to "β", "\\gamma" to "γ", "\\Gamma" to "Γ", "\\delta" to "δ",
        "\\Delta" to "Δ", "\\epsilon" to "ε", "\\varepsilon" to "ε", "\\zeta" to "ζ", "\\eta" to "η", "\\theta" to "θ",
        "\\Theta" to "Θ", "\\iota" to "ι", "\\kappa" to "κ", "\\lambda" to "λ", "\\Lambda" to "Λ", "\\mu" to "μ",
        "\\nu" to "ν", "\\xi" to "ξ", "\\Xi" to "Ξ", "\\pi" to "π", "\\Pi" to "Π", "\\rho" to "ρ", "\\sigma" to "σ",
        "\\Sigma" to "Σ", "\\tau" to "τ", "\\upsilon" to "υ", "\\phi" to "φ", "\\Phi" to "Φ", "\\chi" to "χ",
        "\\psi" to "ψ", "\\Psi" to "Ψ", "\\omega" to "ω", "\\Omega" to "Ω", "\\hbar" to "ℏ", "\\ell" to "ℓ",
        "\\partial" to "∂", "\\nabla" to "∇", "\\forall" to "∀", "\\exists" to "∃", "\\emptyset" to "∅",
        "\\varnothing" to "∅", "\\aleph" to "ℵ",
        "\\times" to "×", "\\div" to "÷", "\\pm" to "±", "\\mp" to "∓", "\\cdot" to "·", "\\ast" to "∗",
        "\\star" to "⋆", "\\circ" to "∘", "\\bullet" to "•", "\\oplus" to "⊕", "\\otimes" to "⊗",
        "\\leq" to "≤", "\\le" to "≤", "\\geq" to "≥", "\\ge" to "≥", "\\neq" to "≠", "\\ne" to "≠",
        "\\approx" to "≈", "\\simeq" to "≃", "\\cong" to "≅", "\\equiv" to "≡", "\\sim" to "∼", "\\propto" to "∝",
        "\\lll" to "⋘", "\\ggg" to "⋙", "\\ll" to "≪", "\\gg" to "≫",
        "\\subseteq" to "⊆", "\\supseteq" to "⊇", "\\subset" to "⊂", "\\supset" to "⊃", "\\notin" to "∉",
        "\\in" to "∈", "\\cup" to "∪", "\\cap" to "∩", "\\setminus" to "∖", "\\int" to "∫", "\\iint" to "∬", "\\oint" to "∮", "\\sum" to "∑", "\\prod" to "∏",
        "\\wedge" to "∧", "\\vee" to "∨", "\\neg" to "¬", "\\lnot" to "¬",
        "\\Rightarrow" to "⇒", "\\Leftarrow" to "⇐", "\\Leftrightarrow" to "⇔", "\\implies" to "⟹", "\\iff" to "⟺",
        "\\longrightarrow" to "⟶", "\\rightarrow" to "→", "\\leftarrow" to "←", "\\mapsto" to "↦",
        "\\uparrow" to "↑", "\\downarrow" to "↓", "\\to" to "→", "\\gets" to "←",
        "\\ldots" to "…", "\\dots" to "…", "\\cdots" to "⋯", "\\vdots" to "⋮",
        "\\langle" to "⟨", "\\rangle" to "⟩", "\\lvert" to "|", "\\rvert" to "|", "\\lVert" to "‖", "\\rVert" to "‖",
        "\\Vert" to "‖", "\\vert" to "|", "\\perp" to "⊥", "\\parallel" to "∥", "\\angle" to "∠",
        "\\degree" to "°", "\\percent" to "%", "\\prime" to "′", "\\surd" to "√",
        "\\pmod" to " mod ",
    )

    /** The index of the `{` at [open] and its matching `}`, counting nesting; null when the braces are not closed. */
    private fun brace(s: String, open: Int): Pair<Int, Int>?
    {
        if (open < 0 || open >= s.length || s[open] != '{') return null
        var depth = 0; var i = open
        while (i < s.length)
        {
            if (s[i] == '\\') { i += 2; continue }
            if (s[i] == '{') depth++
            else if (s[i] == '}') { depth--; if (depth == 0) return Pair(open, i) }
            i++
        }
        return null
    }
}
