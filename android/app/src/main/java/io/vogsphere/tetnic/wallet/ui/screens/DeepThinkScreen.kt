package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.research.DeepView
import io.vogsphere.tetnic.wallet.research.LogLine
import io.vogsphere.tetnic.wallet.research.MindView
import io.vogsphere.tetnic.wallet.research.ResearchActions
import io.vogsphere.tetnic.wallet.research.ResearchWords
import io.vogsphere.tetnic.wallet.research.Talk
import io.vogsphere.tetnic.wallet.ui.components.DeepHead
import io.vogsphere.tetnic.wallet.ui.components.Dots
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.MarkdownText
import io.vogsphere.tetnic.wallet.ui.components.Meter
import io.vogsphere.tetnic.wallet.ui.components.MindCurves
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.research.answer
import io.vogsphere.tetnic.wallet.research.before
import io.vogsphere.tetnic.wallet.ui.components.glow
import io.vogsphere.tetnic.wallet.ui.components.mindColour
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import java.util.Locale

internal fun figure(n: Long): String = String.format(Locale.US, "%,d", n)

/** Deep thinking: the head with its minds, a place to ask, every mind to open, and the knobs. [wide]: two columns. */
@Composable
internal fun DeepThinkPart(v: DeepView, act: ResearchActions, wide: Boolean) {
    Text(ResearchWords.DEEP_THINKING, color = Tet.Muted, style = Type.body, modifier = Modifier.tour("sentence"))
    if (v.supported == false) { QuietCard(Modifier.fillMaxWidth()) { Text("This tetnic cannot think deeply yet. A newer version can.", color = Tet.Ink, style = Type.body) }; return }
    HeadCard(v, wide)
    if (wide) {
        val (ask, knobs) = deepSplitWide()
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { AskCard(v, act, Modifier.weight(ask)); Knobs(v, act, Modifier.weight(knobs)) }
    }
    else { AskCard(v, act); Knobs(v, act) }
}

/** The wide split: asking gets [first], the knobs [second]. The knobs are the narrow column, which is why their words
 *  sit above their buttons and not beside them (app 31, Claude's point 1). */
internal fun deepSplitWide(): Pair<Float, Float> = 1.7f to 1f

@Composable
private fun HeadCard(v: DeepView, wide: Boolean) {
    val shape = RoundedCornerShape(22.dp)
    val look = Modifier.fillMaxWidth().clip(shape).background(Tet.Card).drawBehind { glow() }.border(1.dp, Tet.Line, shape)
    if (wide) Row(look.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        DeepHead(v.shown, v.open, Modifier.weight(1f).aspectRatio(.86f).tour("regions"))
        Column(Modifier.weight(1.35f)) { MindCurves(v.shown, Modifier.fillMaxWidth().height(210.dp).tour("curves")); Seats(v) }
    } else Column(look.padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        DeepHead(v.shown, v.open, Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(.9f).tour("regions"))
        MindCurves(v.shown, Modifier.fillMaxWidth().height(150.dp).tour("curves")); Seats(v)
    }
}

@Composable
private fun Seats(v: DeepView) {
    val free = v.seatsFree; val all = v.seatsTotal
    Text(if (free == null || all == null || all == 0) "" else "$free of $all seats free. Every mind takes one while it thinks.",
        color = Tet.Muted, style = Type.small, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).tour("seats"))
}

// ---- ask ----------------------------------------------------------------------------------------------------------------

@Composable
private fun AskCard(v: DeepView, act: ResearchActions, modifier: Modifier = Modifier) = GlowCard(modifier.fillMaxWidth()) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ModelChoice(v, act, Modifier.weight(1f))
            Text("Think deeply", color = Tet.Muted, style = Type.small, maxLines = 1)
            TetSwitch(v.on) { act.deep(it) }
        }
        if (v.talk.isEmpty() && !v.asking) Text(ResearchWords.DEEP_THINKING_HINT, color = Tet.Muted, style = Type.small)
        v.before().forEach { Bubble(it) }
        if (v.shown.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.tour("words")) { v.shown.sortedBy { if (it.number == 1) 99 else it.number }.forEach { MindCard(it) } }
            if (v.asking && !v.open) Dots()
            v.answer()?.let { Bubble(it) }
            if (v.took != null) Numbers(v)
        } else if (v.asking) Dots()
        v.error?.let { Text(it, color = Tet.Down, style = Type.small) }
        var text by rememberSaveable { mutableStateOf("") }
        TetField(text, "Your question", words = true) { text = it }
        // The keyboard goes away when the question is asked (Claude, app 31, 2026-12-20: it stayed open and covered
        // the minds, which is the whole point of asking). Clearing focus too, so it does not come back on the next frame.
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (v.asking) SoftButton("Stop", icon = TetIcons.Stop) { keyboard?.hide(); focusManager.clearFocus(); act.stop() }
            else MainButton("Ask", enabled = text.isNotBlank() && v.model.isNotBlank()) {
                keyboard?.hide(); focusManager.clearFocus(); act.ask(text.trim()); text = ""
            }
        }
    }
}

@Composable
private fun ModelChoice(v: DeepView, act: ResearchActions, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.clip(CircleShape).background(Tet.CardHi).border(1.dp, Tet.Line, CircleShape).clickable(enabled = v.models.size > 1, role = Role.Button) { open = true }
            .padding(horizontal = 14.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(v.model.ifBlank { "No model" }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (v.models.size > 1) Icon(TetIcons.Down, "Choose a model", tint = Tet.Muted, modifier = Modifier.size(16.dp))
        }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(18.dp), containerColor = Tet.CardHi) {
            v.models.forEach { m -> DropdownMenuItem({ Text(m, color = if (m == v.model) Tet.Green else Tet.Ink, style = Type.body) }, { open = false; act.model(m) }) }
        }
    }
}

@Composable
private fun Bubble(t: Talk) = Row(Modifier.fillMaxWidth(), horizontalArrangement = if (t.mine) Arrangement.End else Arrangement.Start) {
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.widthIn(max = 520.dp).padding(start = if (t.mine) 32.dp else 0.dp).clip(shape).background(if (t.mine) Tet.AccentSoft else Tet.Bg)
        .border(1.dp, if (t.mine) Tet.AccentSoft else if (t.failed) Tet.Down else Tet.Green, shape).padding(horizontal = 14.dp, vertical = 10.dp)) {
        if (t.mine) Text(t.text, color = Tet.Ink, style = Type.body) else MarkdownText(t.text)
    }
}

// ---- minds --------------------------------------------------------------------------------------------------------------

/** One mind: its part, how it goes, and behind a tap everything it thought, said, called and heard. */
@Composable
internal fun MindCard(m: MindView, startsOpen: Boolean = false) {
    var open by rememberSaveable(m.number) { mutableStateOf(startsOpen) }
    val shape = RoundedCornerShape(14.dp); val lines = m.log?.log.orEmpty()
    Column(Modifier.fillMaxWidth().clip(shape).background(Tet.CardHi).border(1.dp, Tet.Line, shape).animateContentSize()) {
        Row(Modifier.fillMaxWidth().clickable(enabled = lines.isNotEmpty(), role = Role.Button) { open = !open }.padding(horizontal = 14.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(mindColour(m.number), CircleShape))
            Column(Modifier.weight(1f)) {
                Text("Mind ${m.number}", color = Tet.Ink, style = Type.h)
                Text(m.role.ifBlank { if (m.number == 1) "leads, and answers you" else "no part given" }, color = Tet.Muted, style = Type.small)
                val count = listOfNotNull(if (m.tokens > 0) "${figure(m.tokens)} tokens" else null, m.seconds?.let { "$it s" }, m.log?.sure?.let { "$it % sure" }).joinToString(" · ")
                if (count.isNotEmpty()) Text(count, color = Tet.Faint, style = Type.small)
            }
            when (m.state) {
                "done" -> Pill("done", kind = PillKind.Ok)
                "failed" -> Pill("failed", kind = PillKind.Bad)
                "waiting" -> Pill("waits")
                "method" -> Pill("looks it up", kind = PillKind.Warn)
                else -> Pill("thinks", kind = PillKind.Warn)
            }
            if (lines.isNotEmpty()) Icon(if (open) TetIcons.Up else TetIcons.Down, if (open) "Close" else "Open", tint = Tet.Muted, modifier = Modifier.size(18.dp))
        }
        val last = m.log?.conclusion ?: m.words
        if (!open && last.isNotBlank()) Text(last, color = Tet.Ink, style = Type.small, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 34.dp, end = 14.dp, bottom = 12.dp))
        if (open) lines.forEach { HorizontalDivider(thickness = 1.dp, color = Tet.Line); LogPart(it) }
    }
}

@Composable
private fun LogPart(l: LogLine) {
    var open by rememberSaveable(l.at, l.kind, l.text.length) { mutableStateOf(l.openByDefault) }
    val machine = l.kind == "call" || l.kind == "result"
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(l.kindWords(), color = Tet.Muted, style = Type.tiny, modifier = Modifier.weight(1f))
            if (!open) Text("${figure(l.text.length.toLong())} letters", color = Tet.Faint, style = Type.small)
            Icon(if (open) TetIcons.Up else TetIcons.Down, if (open) "Close" else "Open", tint = Tet.Faint, modifier = Modifier.size(15.dp))
        }
        if (open) Text(l.text, color = if (l.kind == "thinks") Tet.Muted else Tet.Ink, style = if (machine) Type.mono else Type.small)
    }
}

@Composable
private fun Numbers(v: DeepView) {
    val all = v.shown.sumOf { it.tokens }; val took = v.took ?: return
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("Time" to "$took s", "Tokens" to figure(all), "A second" to if (took > 0) figure(all / took) else "–", "Minds" to v.shown.size.toString()).forEach { (name, n) ->
            Column(Modifier.weight(1f)) { Text(name, color = Tet.Muted, style = Type.small, maxLines = 1); Text(n, color = Tet.Ink, style = Type.head, maxLines = 1) }
        }
    }
    Text("Tokens each mind wrote", color = Tet.Ink, style = Type.h)
    val most = v.shown.maxOfOrNull { it.tokens }?.coerceAtLeast(1) ?: 1
    v.shown.forEach { m ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Mind ${m.number}", color = Tet.Muted, style = Type.small, modifier = Modifier.width(52.dp))
            Meter(m.tokens.toFloat() / most, Modifier.weight(1f), mindColour(m.number))
            Text(if (m.number == 1 && m.tokens == 0L) "–" else figure(m.tokens), color = Tet.Ink, style = Type.small, textAlign = TextAlign.End, modifier = Modifier.width(54.dp))
        }
    }
}

// ---- knobs --------------------------------------------------------------------------------------------------------------

@Composable
private fun Knobs(v: DeepView, act: ResearchActions, modifier: Modifier = Modifier) = QuietCard(modifier.fillMaxWidth()) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Knobs", color = Tet.Ink, style = Type.h)
        Knob(ResearchWords.KNOB_MINDS, "They think at the same time.", v.minds, v.rules?.minds, 1, act::minds)
        Knob(ResearchWords.KNOB_FORKS, "1: a mind does not fork again.", v.depth, v.rules?.depth, 1, act::depth)
        Knob(ResearchWords.KNOB_MINUTES, "Then they must come to an end.", v.minutes, v.rules?.minutes, 5, act::minutes)
        v.always?.let { on ->
            HorizontalDivider(thickness = 1.dp, color = Tet.Line)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) { Text("Always, with this key", color = Tet.Ink, style = Type.h); Text(ResearchWords.DEEP_THINKING_KEY, color = Tet.Muted, style = Type.small) }
                TetSwitch(on) { act.always(it) }
            }
        }
    }
}

/**
 * The knob's words are ABOVE its buttons, never beside them (Claude, app 31, 2026-12-20: on a wide screen the
 * knobs card is the narrow column of the split, and "Minutes" broke in the middle of the word).
 *
 * <p>One rule for every width, so a phone and a tablet read the same shape: the name and its sentence get the whole
 * card, and the row of buttons gets the whole card below them. A knob is three lines tall instead of one, and the
 * card is short, so the page pays little for it.
 */
@Composable
private fun Knob(name: String, says: String, value: Int?, range: IntRange?, step: Int, set: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(name, color = Tet.Ink, style = Type.h)
        Text(says, color = Tet.Muted, style = Type.small)
        KnobButtons(name, value, range, step, set)
    }
}

@Composable
private fun KnobButtons(name: String, value: Int?, range: IntRange?, step: Int, set: (Int) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val r = range ?: 1..1; val now = value ?: 0
        val down = if (now <= step) 1 else now - step; val up = if (now < step) step else now + step
        Turn("–", "$name: less", value != null && now > r.first) { set(down.coerceIn(r)) }
        Text(value?.toString() ?: "–", color = Tet.Ink, style = Type.head, textAlign = TextAlign.Center, modifier = Modifier.width(38.dp))
        Turn("+", "$name: more", value != null && now < r.last) { set(up.coerceIn(r)) }
    }

@Composable
private fun Turn(sign: String, says: String, on: Boolean, go: () -> Unit) =
    Box(Modifier.size(40.dp).clip(CircleShape).background(Tet.CardHi).border(1.dp, Tet.Line, CircleShape).clickable(enabled = on, onClickLabel = says, role = Role.Button, onClick = go), contentAlignment = Alignment.Center) {
        Text(sign, color = if (on) Tet.Ink else Tet.Faint, style = Type.head)
    }
