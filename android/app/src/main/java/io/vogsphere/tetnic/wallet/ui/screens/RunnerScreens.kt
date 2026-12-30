package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.components.DoorRow
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.Waiting
import io.vogsphere.tetnic.wallet.ui.components.ago
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.shortNumber
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.Conversation
import io.vogsphere.tetnic.wallet.wallet.RouteTo
import io.vogsphere.tetnic.wallet.wallet.Runners
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry

/*
 * The runners of a tetnic, as one list: every conversation over completions, the proxy, a route or the playground. And the
 * tetnics a chat can think on.
 */

fun iconOfKind(kind: String): ImageVector = when (kind) { "proxy" -> TetIcons.Cloud; "route" -> TetIcons.Route; "playground" -> TetIcons.Play; else -> TetIcons.Chat }
fun sayOfKind(kind: String): String = when (kind) { "proxy" -> "Outside service"; "route" -> "Route"; "playground" -> "Agent"; else -> "Chat" }

/** What was read and written, in the tetnic's own counts; what it does not know is not said. */
fun conversationLine(c: Conversation): String = listOfNotNull(
    c.read?.let { shortNumber(it.toDouble()) + " read" }, c.written?.let { shortNumber(it.toDouble()) + " written" },
    c.answers?.let { if (it == 1L) "1 answer" else "$it answers" }, c.state.takeIf { it.isNotBlank() }).joinToString(" · ")

/** What this key used on a tetnic it routed to, or why that is not known. */
fun usedLine(r: RouteTo): String = r.error ?: r.used?.takeIf { it.calls > 0 }?.let { "You used ${shortNumber(it.read.toDouble())} read and ${shortNumber(it.written.toDouble())} written there, in ${if (it.calls == 1L) "1 answer" else "${it.calls} answers"}" } ?: "Not used yet"

/** The tetnics this chat can think on: in a sheet on a phone, under the chats where there is room. [now] is the one it thinks on, null for here. [onSay] gets the words for the chat. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RouteList(entry: TetnicEntry, now: String?, onSay: (String) -> Unit) {
    val got = load(entry.id, entry.url) { AdminClient(entry.url, entry.token).routes() }
    val here = entry.tokenLabel.ifBlank { "this tetnic" }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (now == null) "Here, on $here. Another tetnic can think for it: the chat, its methods and your key stay here."
             else "On $now. The chat, its methods and your key stay on $here.", color = Tet.Muted, style = Type.small)
        if (now != null) QuietCard(Modifier.fillMaxWidth(), Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { DoorRow(TetIcons.Chip, "Back here", "Think on $here again") { onSay("!route off") } }
        Waiting(got, "the tetnics")
        val all = got.value
        if (all != null && all.isEmpty()) Text("$here knows no other tetnics yet. An administrator adds them under Models and routes.", color = Tet.Muted, style = Type.small)
        else if (all != null) RowsCard(all) { r ->
            val on = r.name.equals(now, ignoreCase = true)
            Column(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onSay(Runners.routeCommand(r.name)) }, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(TetIcons.Route, if (r.error != null) Tet.Warn else Tet.Green)
                    Column(Modifier.weight(1f)) {
                        Text(r.name, color = if (on) Tet.Green else Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(usedLine(r), color = if (r.error != null) Tet.Warn else Tet.Muted, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (on) Pill("now", kind = PillKind.Ok) else if (!r.verified) Pill("not verified", kind = PillKind.Warn)
                }
                // Its models by name; a tetnic that names none thinks with its own.
                val named = r.models.filter { it.substringBefore('@').isNotBlank() }
                if (named.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    named.forEach { m -> SoftButton(m.substringBefore('@'), small = true) { onSay(Runners.routeCommand(r.name, m)) } }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteSheet(entry: TetnicEntry, now: String?, onClose: () -> Unit, onSay: (String) -> Unit) =
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Tet.Card, contentColor = Tet.Ink) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Where this chat thinks", color = Tet.Ink, style = Type.head)
            RouteList(entry, now, onSay)
        }
    }
