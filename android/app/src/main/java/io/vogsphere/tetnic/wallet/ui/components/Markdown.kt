package io.vogsphere.tetnic.wallet.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.theme.Mono
import io.vogsphere.tetnic.wallet.ui.theme.Tet

/**
 * Markdown for the agent's chat bubbles (Claude, 2026-12-17): the simple marks a model actually writes —
 * headings, bold, italic, inline code, fenced code blocks, lists and a thin rule — drawn in the bubble.
 * One small file of our own with an AnnotatedString, no new library, no HTML. A link is one where the page says what a tap does ([LocalLinks]), else its text.
 * The person's own messages are never parsed. An unfinished ** while an answer streams is shown as typed,
 * so nothing flickers or disappears. A table stands in even columns and scrolls sideways.
 */

/** One styled run of text inside a paragraph, heading or list item. */
enum class MdStyle { PLAIN, BOLD, ITALIC, CODE }

data class MdSpan(val text: String, val style: MdStyle = MdStyle.PLAIN, val link: String? = null)

/** A block of a parsed answer. */
sealed interface MdBlock {
    data class Paragraph(val spans: List<MdSpan>) : MdBlock
    data class Heading(val level: Int, val spans: List<MdSpan>) : MdBlock
    data class Bullets(val items: List<List<MdSpan>>) : MdBlock
    data class Numbers(val items: List<List<MdSpan>>, val first: Int = 1) : MdBlock
    data class Code(val code: String, val language: String) : MdBlock
    data object Rule : MdBlock
}

/**
 * The parser: pure and JVM-testable (see MarkdownTest). [MarkdownText] renders what it returns.
 *
 * An unfinished marker is never swallowed: a `**`, `*` or backtick with no closing partner yet is shown
 * exactly as typed, so a streaming answer keeps every character and does not flicker while the pair is
 * still open. Links become their label as plain text.
 */
object Markdown {
    private val headingRe = Regex("^(#{1,6})\\s+(.*)$")
    private val bulletRe = Regex("^[-*+]\\s+(.*)$")
    private val numberRe = Regex("^(\\d+)\\.\\s+(.*)$")
    private val tableLineRe = Regex("^\\|[\\s:|-]*-[\\s:|-]*$")
    private fun begins(t: String) = t.startsWith("```") || t.startsWith("|") || ruleRe.matches(t) || headingRe.matches(t) || bulletRe.matches(t) || numberRe.matches(t)
    private val ruleRe = Regex("^(-{3,}|\\*{3,}|_{3,})$")

    /** [wrapped]: the text was broken into lines of a fixed width, so a line end inside a paragraph means nothing. */
    fun parse(text: String, wrapped: Boolean = false): List<MdBlock> {
        val lines = text.split("\n")
        val blocks = mutableListOf<MdBlock>()
        val para = StringBuilder()
        fun flushPara() {
            val t = para.toString().trim()
            if (t.isNotEmpty()) blocks.add(MdBlock.Paragraph(inline(t)))
            para.setLength(0)
        }
        var i = 0
        while (i < lines.size) {
            val trimmed = lines[i].trim()
            // Fenced code block: everything until the closing fence, kept verbatim.
            if (trimmed.startsWith("```")) {
                flushPara()
                val lang = trimmed.removePrefix("```").trim()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    if (code.isNotEmpty()) code.append("\n")
                    code.append(lines[i])
                    i++
                }
                if (i < lines.size) i++ // skip the closing fence
                blocks.add(MdBlock.Code(code.toString(), lang))
                continue
            }
            if (ruleRe.matches(trimmed)) { flushPara(); blocks.add(MdBlock.Rule); i++; continue }
            val h = headingRe.find(trimmed)
            if (h != null) {
                flushPara()
                blocks.add(MdBlock.Heading(h.groupValues[1].length, inline(h.groupValues[2])))
                i++
                continue
            }
            val b = bulletRe.find(trimmed)
            val n = numberRe.find(trimmed)
            if (b != null || n != null) {
                flushPara()
                val ordered = n != null
                val first = n?.groupValues?.get(1)?.toIntOrNull() ?: 1
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val t2 = lines[i].trim()
                    val m = if (ordered) numberRe.find(t2) else bulletRe.find(t2)
                    // An item goes on in the lines below it, until an empty line or something else begins.
                    if (m != null) items.add(if (ordered) m.groupValues[2] else m.groupValues[1])
                    else if (t2.isNotEmpty() && !begins(t2)) items[items.size - 1] = items.last() + " " + t2
                    else break
                    i++
                }
                val spans = items.map { inline(it) }
                blocks.add(if (ordered) MdBlock.Numbers(spans, first) else MdBlock.Bullets(spans))
                continue
            }
            if (trimmed.startsWith("|") && i + 1 < lines.size && tableLineRe.matches(lines[i + 1].trim())) {
                flushPara()
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    val row = lines[i].trim()
                    if (!tableLineRe.matches(row)) rows.add(row.trim('|').split("|").map { it.trim().replace("**", "").replace("`", "") })
                    i++
                }
                val wide = (0 until rows.maxOf { it.size }).map { c -> rows.maxOf { it.getOrElse(c) { "" }.length } }
                blocks.add(MdBlock.Code(rows.joinToString("\n") { row -> row.mapIndexed { c, x -> x.padEnd(wide[c]) }.joinToString("   ").trimEnd() }, "table"))
                continue
            }
            if (trimmed.isEmpty()) { flushPara(); i++; continue }
            if (para.isNotEmpty()) para.append(if (wrapped) " " else "\n")
            para.append(trimmed)
            i++
        }
        flushPara()
        return blocks
    }

    /** Inline marks within one line: **bold**, *italic*, `code`, [link](url). A marker with no partner
     *  yet is appended as typed, so an unfinished ** while streaming is not swallowed. */
    internal fun inline(s: String): List<MdSpan> {
        val out = mutableListOf<MdSpan>()
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) { out.add(MdSpan(plain.toString(), MdStyle.PLAIN)); plain.setLength(0) }
        }
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '`') {
                val end = s.indexOf('`', i + 1)
                if (end > i) { flush()
                    val code = s.substring(i + 1, end); val l = linkRe.matchEntire(code.trim())
                    out.add(if (l != null) MdSpan(linkName(code.trim()), MdStyle.PLAIN, code.trim()) else MdSpan(code, MdStyle.CODE)); i = end + 1; continue }
                plain.append(c); i++; continue
            }
            if (c == '$' || c == '\\') {
                // A formula, said in words: `$$x + 1$$` and `$x$` arrive from the model and are unreadable as signs.
                val m = MathWords.span(s, i)
                if (m != null) { flush(); out.add(MdSpan(MathWords.toWords(m.first), MdStyle.PLAIN)); i = m.second; continue }
                plain.append(c); i++; continue
            }
            if (c == '*' && i + 1 < s.length && s[i + 1] == '*') {
                val end = s.indexOf("**", i + 2)
                if (end >= 0) { flush(); out.add(MdSpan(MathWords.replace(s.substring(i + 2, end)), MdStyle.BOLD)); i = end + 2; continue }
                plain.append("**"); i += 2; continue // unfinished ** shown as typed
            }
            if (c == '*') {
                val end = s.indexOf('*', i + 1)
                if (end > i) { flush(); out.add(MdSpan(MathWords.replace(s.substring(i + 1, end)), MdStyle.ITALIC)); i = end + 1; continue }
                plain.append(c); i++; continue
            }
            if (c == '[') {
                val cb = s.indexOf(']', i + 1)
                if (cb > i && cb + 1 < s.length && s[cb + 1] == '(') {
                    val cp = s.indexOf(')', cb + 2)
                    if (cp > cb) {
                        val label = s.substring(i + 1, cb)
                        val url = s.substring(cb + 2, cp)
                        flush(); out.add(MdSpan(label.ifBlank { linkName(url) }, MdStyle.PLAIN, url.takeIf { linkRe.matches(it) })); i = cp + 1; continue
                    }
                }
                plain.append(c); i++; continue
            }
            if ((c == 'h' || c == 'm' || c == 'u') && (i == 0 || !s[i - 1].isLetterOrDigit())) {
                val l = linkRe.matchAt(s, i)
                if (l != null) { val url = l.value.trimEnd('.', ',', ':', ';', '!', '?', '*', '_'); flush(); out.add(MdSpan(linkName(url), MdStyle.PLAIN, url)); i += url.length; continue }
            }
            plain.append(c); i++
        }
        flush()
        return out
    }

    /** What a tap can open: a page of the web, or another memory. Everything else that looks like a link stays text. */
    private val linkRe = Regex("(?:(?:url://)?https?://|memory://)[^\\s<>()\\[\\]\"|`]+")

    /** A memory's address is its fingerprint, which says nothing to a person; its beginning is enough to tell two apart. */
    fun linkName(url: String): String = memoryOf(url)?.let { "memory ${it.take(10)}" } ?: url.removePrefix("url://").removePrefix("https://").removePrefix("http://").trimEnd('/')

    /** The memory that `memory://<id>` or `memory://<group>/<generation>/<id>` names, or null. */
    fun memoryOf(url: String): String? = url.takeIf { it.startsWith("memory://") }?.substringAfterLast('/')?.takeIf { it.matches(Regex("[0-9a-zA-Z]{8,128}")) }
}

/** What the memories that a text links to are called, by their id; one that is missing cannot be read here. Null: not known. */
val LocalTitles = androidx.compose.runtime.staticCompositionLocalOf<Map<String, String>?> { null }

/** What a tap on a link does; without one, links are shown as text. */
val LocalLinks = androidx.compose.runtime.staticCompositionLocalOf<((String) -> Unit)?> { null }

/** Draws a parsed answer. Used only for the agent's bubbles; the person's messages stay as typed. */
@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier, wrapped: Boolean = false) {
    val blocks = remember(text, wrapped) { Markdown.parse(text, wrapped) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block -> MarkdownBlock(block) }
    }
}

@Composable
private fun MarkdownBlock(block: MdBlock) {
    when (block) {
        is MdBlock.Paragraph -> Text(annotated(block.spans, LocalLinks.current, LocalTitles.current), color = Tet.Ink, style = MaterialTheme.typography.bodyMedium)
        is MdBlock.Heading -> Text(
            annotated(block.spans, LocalLinks.current, LocalTitles.current), color = Tet.Ink, modifier = Modifier.padding(top = if (block.level <= 2) 8.dp else 4.dp),
            style = when (block.level) { 1 -> Type.big; 2 -> Type.head; else -> Type.h },
        )
        is MdBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            block.items.forEach { item ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", color = Tet.Teal, style = MaterialTheme.typography.bodyMedium)
                    Text(annotated(item, LocalLinks.current, LocalTitles.current), color = Tet.Ink, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        is MdBlock.Numbers -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            block.items.forEachIndexed { index, item ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${block.first + index}.", color = Tet.Teal, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                    Text(annotated(item, LocalLinks.current, LocalTitles.current), color = Tet.Ink, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        is MdBlock.Code -> if (block.language == "table") TableBlock(block.code) else CodeBlock(block.code)
        is MdBlock.Rule -> Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).height(1.dp).background(Tet.Line))
    }
}

private fun annotated(spans: List<MdSpan>, open: ((String) -> Unit)?, titles: Map<String, String>?): AnnotatedString = buildAnnotatedString {
    spans.forEach { span ->
        val style = when (span.style) {
            MdStyle.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
            MdStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
            MdStyle.CODE -> SpanStyle(fontFamily = Mono, color = Tet.Lime)
            MdStyle.PLAIN -> SpanStyle()
        }
        if (span.link != null && open != null) {
            pushLink(LinkAnnotation.Clickable("link", TextLinkStyles(SpanStyle(color = if (titles != null && Markdown.memoryOf(span.link)?.let { it !in titles } == true) Tet.Muted else Tet.Green, textDecoration = TextDecoration.Underline))) { open(span.link) })
            // Words the writer chose stay; a bare address becomes the title of what it leads to.
            append(if (span.text == Markdown.linkName(span.link)) Markdown.memoryOf(span.link)?.let { titles?.get(it) } ?: span.text else span.text)
            pop()
            return@forEach
        }
        pushStyle(style)
        append(span.text)
        pop()
    }
}

/** A fenced code block: JetBrains Mono, scrolling sideways when the line is longer than the bubble. */
@Composable
private fun CodeBlock(code: String) {
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.fillMaxWidth().background(Tet.Bg, shape).border(1.dp, Tet.Line, shape)) {
        Box(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(code, color = mix(Tet.Ink, Tet.Green, 0.25f), style = Type.mono.copy(lineHeight = 19.sp))
        }
    }
}
/** The cells of a table that the parser wrote as lines of equal columns: every column begins where it does in the first line. */
internal fun tableCells(code: String): List<List<String>> {
    val lines = code.lines()
    val starts = Regex("\\S+(?: {1,2}\\S+)*").findAll(lines.firstOrNull().orEmpty()).map { it.range.first }.toList()
    return lines.map { l -> starts.mapIndexed { c, from -> if (from >= l.length) "" else l.substring(from, minOf(l.length, starts.getOrElse(c + 1) { l.length })).trim() } }
}

/** A table: the head in small quiet letters on a raised line, thin lines between the rows, figures at the right. */
@Composable
private fun TableBlock(code: String) {
    val rows = remember(code) { tableCells(code) }
    val shape = RoundedCornerShape(14.dp)
    val figure = Regex("[-+−]?[\\d.,]+ ?[%A-Za-z°$€]{0,4}")
    Column(Modifier.fillMaxWidth().clip(shape).background(Tet.Bg).border(1.dp, Tet.Line, shape)) {
        rows.forEachIndexed { r, row ->
            if (r > 1) Box(Modifier.fillMaxWidth().height(1.dp).background(Tet.Line))
            Row(Modifier.fillMaxWidth().background(if (r == 0) Tet.CardHi else Color.Transparent).padding(horizontal = 12.dp, vertical = if (r == 0) 8.dp else 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEachIndexed { c, cell ->
                    val right = c > 0 && rows.drop(1).all { it.getOrElse(c) { "" }.let { x -> x.isEmpty() || figure.matches(x) } }
                    Text(cell, color = if (r == 0) Tet.Muted else Tet.Ink, style = if (r == 0) Type.tiny else Type.small, modifier = Modifier.weight(if (c == 0) 1.4f else 1f),
                        textAlign = if (right) androidx.compose.ui.text.style.TextAlign.End else androidx.compose.ui.text.style.TextAlign.Start)
                }
            }
        }
    }
}
