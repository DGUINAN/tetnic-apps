package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.Section
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.Hardware
import io.vogsphere.tetnic.wallet.wallet.Runners
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry

/** Green while there is room, amber when it gets tight, red when it is nearly full. */
private fun tone(part: Float): Color = when { part >= 0.92f -> Tet.Down; part >= 0.75f -> Tet.Warn; else -> Tet.Green }

/** A round gauge as in the concept: three quarters of a ring, filled as far as [part] goes, the number in the middle. */
@Composable
private fun Dial(part: Float?, title: String, below: String, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(part ?: 0f, tween(600), label = title)
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = "$title ${part?.let { Hardware.percent(it) } ?: "not told"}, $below" }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(92.dp)) {
                val w = 9.dp.toPx(); val box = Size(size.width - w, size.height - w); val at = Offset(w / 2, w / 2)
                drawArc(Tet.Line, 135f, 270f, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
                if (part != null && shown > 0.005f) drawArc(tone(shown), 135f, 270f * shown, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
            }
            Text(part?.let { Hardware.percent(it) } ?: "–", color = if (part == null) Tet.Faint else Tet.Ink, style = Type.h)
        }
        Text(title, color = Tet.Ink, style = Type.small)
        Text(below, color = Tet.Muted, style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Admin, Live: the machine this tetnic runs on. Read again every few
 * seconds while the page is open. Not there at all on a tetnic that does not tell it yet.
 */
@Composable
fun LiveMachine(entry: TetnicEntry) {
    val ask = remember(entry.id, entry.token) { AdminClient(entry.url, entry.token, 8_000) }
    val h = load(entry.id, entry.token, "hardware", everyMs = 5_000) { ask.hardware() }.value ?: return
    Section("This machine")
    QuietCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Dial(h.cpuPart, "Processors", listOfNotNull(h.cpus?.let { "$it" }, h.load1?.let { "load " + String.format(java.util.Locale.US, "%.2f", it) }).joinToString(", ").ifBlank { "not told" }, Modifier.weight(1f))
            Dial(h.memoryPart, "Memory", if (h.memoryUsed != null && h.memoryTotal != null) "${Runners.bytesText(h.memoryUsed)} of ${Runners.bytesText(h.memoryTotal)}" else "not told", Modifier.weight(1f))
            Dial(h.diskPart, "Disk", h.diskFree?.let { "${Runners.bytesText(it)} free" } ?: "not told", Modifier.weight(1f))
        }
        val figures = listOfNotNull(h.ownMemory?.let { Runners.bytesText(it) to "this tetnic" }, h.threads?.let { "$it" to "threads" },
            h.ownUptime?.let { Hardware.ranFor(it) to "tetnic runs" }, h.uptime?.let { Hardware.ranFor(it) to "machine runs" })
        if (figures.isNotEmpty()) Figures(figures)
    } }
    if (h.cards.isNotEmpty()) RowsCard(h.cards) { c ->
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconChip(TetIcons.Chip)
            Column(Modifier.weight(1f)) {
                Text(c.name.ifBlank { "Graphics card" }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (c.numbers.isNotEmpty()) Text(c.numbers.joinToString(" · ") { (k, v) -> Hardware.cardNumber(k, v) }, color = Tet.Muted, style = Type.small)
            }
        }
    }
}
