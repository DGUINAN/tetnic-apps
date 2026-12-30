package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.research.Decision
import io.vogsphere.tetnic.wallet.research.GroupView
import io.vogsphere.tetnic.wallet.research.ResearchActions
import io.vogsphere.tetnic.wallet.research.ResearchPart
import io.vogsphere.tetnic.wallet.research.ResearchView
import io.vogsphere.tetnic.wallet.research.ResearchWire
import io.vogsphere.tetnic.wallet.research.ResearchWords
import io.vogsphere.tetnic.wallet.ui.PAGE_MOST
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.MarkdownText
import io.vogsphere.tetnic.wallet.ui.components.PageHead
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.Seal
import io.vogsphere.tetnic.wallet.ui.components.Segments
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.Tiles
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Research: deep thinking, blockchain memory and AI consensus, in the portal's words. Everything shown was read from the tetnic. A check that
 * was not made says so, and a number nobody measured is left out.
 */
@Composable
fun ResearchScreen(v: ResearchView, part: ResearchPart, onPart: (ResearchPart) -> Unit, act: ResearchActions, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null) =
    BoxWithConstraints(modifier.widthIn(max = PAGE_MOST.dp)) {
        val wide = maxWidth >= 600.dp; val narrow = maxWidth < 400.dp
        val scroll = rememberScrollState(); val scope = rememberCoroutineScope()
        // On a phone the list stands below the thing it opens: what was chosen comes back into sight.
        val go = object : ResearchActions by act {
            override fun choose(part: ResearchPart, what: Decision) { act.choose(part, what); if (!wide) scope.launch { scroll.animateScrollTo(0) } }
        }
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.tour("title")) { PageHead(ResearchWords.TITLE, onBack = onBack) { Pill("Preview") } }
            Segments(ResearchPart.entries.map { if (narrow) it.short else it.label }, part.ordinal) { onPart(ResearchPart.entries[it]) }
            when (part) {
                ResearchPart.Deep -> Column(Modifier.tour("deep"), verticalArrangement = Arrangement.spacedBy(12.dp)) { DeepThinkPart(v.deep, go, wide) }
                ResearchPart.Improbability -> ImprobabilityScreen(act.ask)
                ResearchPart.Memory -> {
                    Text(ResearchWords.MEMORY, color = Tet.Muted, style = Type.body, modifier = Modifier.tour("memory"))
                    GroupPart(part, v.memory, go, wide)
                }
                ResearchPart.Consensus -> {
                    Text(ResearchWords.CONSENSUS, color = Tet.Muted, style = Type.body, modifier = Modifier.tour("consensus"))
                    Quote()
                    GroupPart(part, v.consensus, go, wide)
                    Why()
                }
            }
        }
    }

/** A list of what was signed, and the chosen thing beside its proof. */
@Composable
private fun GroupPart(part: ResearchPart, g: GroupView, act: ResearchActions, wide: Boolean) {
    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ListCard(part, g, act, Modifier.weight(1f))
        Column(Modifier.weight(1.5f), verticalArrangement = Arrangement.spacedBy(12.dp)) { Chosen(part, g); ProofCard(g, act) }
    } else { Chosen(part, g); ProofCard(g, act); ListCard(part, g, act) }
}

private fun kind(d: Decision) = when (d.kind) { "memory" -> "Memory"; "devkey" -> "Developer key"; "towel" -> "Towel"; else -> d.kind }

@Composable
private fun Chosen(part: ResearchPart, g: GroupView) = GlowCard(Modifier.fillMaxWidth()) {
    val d = g.chosen
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (d == null) { Text(g.error ?: if (g.rows == null) "Reading what the group signed…" else ResearchWords.CHOOSE_ONE, color = if (g.error != null) Tet.Down else Tet.Muted, style = Type.body); return@Column }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (d.open) Pill("not decided yet", icon = TetIcons.Info, kind = PillKind.Warn) else Pill("decided", icon = TetIcons.Check, kind = PillKind.Ok)
            Pill(kind(d))
        }
        Text(d.title, color = Tet.Ink, style = Type.head)
        if (d.open) Text("It was proposed to the group. What it says appears when the group has decided.", color = Tet.Muted, style = Type.body)
        else if (!g.words.isNullOrBlank()) MarkdownText(g.words)
        if (d.by.isNotBlank()) Text("By ${d.by}", color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (part == ResearchPart.Consensus) Way(d, g)
    }
}

/** From a proposal to a decision. A step is lit when the blocks show it. */
@Composable
private fun Way(d: Decision, g: GroupView) {
    val s = g.seal; val done = !d.open && g.decidedIn != null
    val steps = listOf(
        Triple("Proposed", g.proposedIn?.let { "in block ${figure(it)}" } ?: "", d.open || done),
        Triple("Checked", if (done) "by each member for itself" else "", done),
        Triple("Quorum", if (done && s != null) "${s.signers.distinct().size} of ${s.members} signed, ${s.needed} needed" else "not reached yet", done && s?.verified == true && s.enough),
        Triple("Decided", g.decidedIn?.let { "in block ${figure(it)}" } ?: "", done))
    Column(Modifier.padding(top = 4.dp)) {
        steps.forEachIndexed { i, (name, says, lit) ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Canvas(Modifier.width(14.dp).fillMaxHeight()) {
                    val x = size.width / 2; val y = 10.dp.toPx(); val next = steps.getOrNull(i + 1)?.third == true
                    if (i > 0) drawLine(if (lit) Tet.Green else Tet.Line, Offset(x, 0f), Offset(x, y), 2.dp.toPx())
                    if (i < steps.lastIndex) drawLine(if (next) Tet.Green else Tet.Line, Offset(x, y), Offset(x, size.height), 2.dp.toPx())
                    drawCircle(if (lit) Tet.Green else Tet.Line, 6.dp.toPx(), Offset(x, y))
                }
                Row(Modifier.padding(bottom = if (i < steps.lastIndex) 12.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, color = if (lit) Tet.Ink else Tet.Muted, style = Type.h, modifier = Modifier.width(78.dp))
                    Text(says, color = Tet.Muted, style = Type.small, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun ProofCard(g: GroupView, act: ResearchActions) = QuietCard(Modifier.fillMaxWidth().tour("proof")) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(ResearchWords.THE_PROOF, color = Tet.Ink, style = Type.h)
        val s = g.seal
        if (s == null) { Text(if (g.chosen == null) ResearchWords.NO_PROOF_YET else g.noProof, color = Tet.Muted, style = Type.body); return@Column }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { SealRing(s) }
        Fact("Signatures") { Checked(if (s.verified == true && !s.enough) false else s.verified) }
        if (g.partOfBlock != null) Fact("Part of the signed block") { Checked(g.partOfBlock) }
        g.proposedIn?.let { Fact("Proposed in block") { Text(figure(it), color = Tet.Ink, style = Type.body) } }
        g.decidedIn?.let { n ->
            Fact("Decided in block", last = true) { Text(figure(n), color = Tet.Ink, style = Type.body) }
            SoftButton("See the block", Modifier.padding(top = 4.dp), icon = TetIcons.Chain, small = true) { act.block(n) }
        }
    }
}

@Composable
private fun Checked(ok: Boolean?) = when (ok) {
    true -> Pill("checked", icon = TetIcons.Check, kind = PillKind.Ok)
    false -> Pill("wrong", icon = TetIcons.Close, kind = PillKind.Bad)
    null -> Pill("not checked", icon = TetIcons.Info, kind = PillKind.Warn)
}

@Composable
private fun Fact(name: String, last: Boolean = false, value: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) { Text(name, color = Tet.Muted, style = Type.body, modifier = Modifier.weight(1f)); value() }
    if (!last) HorizontalDivider(thickness = 1.dp, color = Tet.Line)
}

/** The members of the group in a ring: lit when they signed, joined to the count in the middle. */
@Composable
internal fun SealRing(s: Seal, modifier: Modifier = Modifier.size(232.dp)) {
    val write = rememberTextMeasurer(); val signed = s.signers.distinct()
    Box(modifier.semantics { contentDescription = s.says() }, contentAlignment = Alignment.Center) {
        if (s.members in 1..16) Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2 - 18.dp.toPx(); val dot = (if (s.members <= 10) 17.dp else 13.dp).toPx(); val c = if (s.verified == false) Tet.Down else Tet.Green
            drawCircle(Tet.Line, r, style = Stroke(2.dp.toPx()))
            for (i in 0 until s.members) {
                val a = (-PI / 2 + 2 * PI * i / s.members).toFloat(); val way = Offset(cos(a), sin(a)); val on = i in signed; val at = center + way * r
                if (on) drawLine(c.copy(alpha = .35f), center + way * (r * .56f), center + way * (r - dot), 2.dp.toPx())
                drawCircle(if (on) c else Tet.Card, dot, at)
                if (!on) drawCircle(Tet.Faint, dot, at, style = Stroke(2.dp.toPx()))
                val t = write.measure("${i + 1}", Type.tiny.copy(color = if (on) Tet.OnMain else Tet.Muted)); drawText(t, topLeft = Offset(at.x - t.size.width / 2f, at.y - t.size.height / 2f))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Signed", color = Tet.Muted, style = Type.small); Text("${signed.size} of ${s.members}", color = Tet.Ink, style = Type.big); Text("${s.needed} needed", color = Tet.Muted, style = Type.small)
        }
    }
}

@Composable
private fun ListCard(part: ResearchPart, g: GroupView, act: ResearchActions, modifier: Modifier = Modifier) = QuietCard(modifier.fillMaxWidth(), Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) {
    Text(if (part == ResearchPart.Memory) ResearchWords.MEMORY_LIST else ResearchWords.CONSENSUS_LIST, color = Tet.Ink, style = Type.h, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    val rows = g.rows
    if (rows.isNullOrEmpty()) Text(g.error ?: if (rows == null) "Reading what the group signed…" else ResearchWire.emptyWords(part == ResearchPart.Memory), color = Tet.Muted, style = Type.body, modifier = Modifier.padding(8.dp))
    rows?.forEach { d ->
        val on = d.key == g.chosen?.key
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) Tet.AccentSoft else Tet.Card).semantics { selected = on }.clickable(role = Role.Button) { act.choose(part, d) }
            .padding(horizontal = 8.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(d.title, color = Tet.Ink, style = Type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(if (part == ResearchPart.Consensus) kind(d) else null, d.block?.let { "block ${figure(it)}" }).joinToString(" · "), color = Tet.Muted, style = Type.small)
            }
            if (d.open) Pill("open", kind = PillKind.Warn)
        }
    }
}

@Composable
private fun Quote() = Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    Box(Modifier.width(3.dp).fillMaxHeight().background(Tet.Green))
    Column(Modifier.padding(vertical = 2.dp)) { Text(ResearchWords.QUOTE, color = Tet.Ink, style = Type.head); Text(ResearchWords.QUOTE_BY, color = Tet.Muted, style = Type.small) }
}

@Composable
private fun Why() = QuietCard(Modifier.fillMaxWidth()) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Why this matters", color = Tet.Ink, style = Type.h)
        Tiles(ResearchWords.WHY.map { (name, why) -> { m: Modifier -> Column(m, verticalArrangement = Arrangement.spacedBy(3.dp)) { Text(name, color = Tet.Ink, style = Type.h); Text(why, color = Tet.Muted, style = Type.small) } } }, least = 200)
        Text(ResearchWords.PREVIEW, color = Tet.Muted, style = Type.small, modifier = Modifier.tour("preview"))
    }
}
