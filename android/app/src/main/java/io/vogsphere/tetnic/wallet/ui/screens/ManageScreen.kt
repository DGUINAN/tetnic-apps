package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.Tiles
import io.vogsphere.tetnic.wallet.ui.components.DoorRow
import io.vogsphere.tetnic.wallet.ui.components.Section
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.vogsphere.tetnic.wallet.ui.Dest
import io.vogsphere.tetnic.wallet.ui.Persona
import io.vogsphere.tetnic.wallet.wallet.Rights
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet

/**
 * M-33 (Claude, 2026-12-16): the Manage tab. The prototype's five tabs keep the secondary destinations out
 * of the bottom bar, so they live here as a hub. Each row opens its screen, and Manage stays highlighted in
 * the bar while one of them is open. Rows are the app's own destinations; nothing is invented here.
 *
 * Restyled to the prototype's parts (Claude, 2026-12-16): outlined icons, the rows on one quiet card with
 * thin lines between them (kit.css .list), the same tokens as every other screen.
 */
@Composable
fun ManageScreen(modifier: Modifier = Modifier.fillMaxSize(), admin: Boolean = false, open: Dest? = null, beside: Boolean = false, short: List<Dest>? = null, rights: Rights? = null, persona: Persona? = null, onPersona: () -> Unit = {}, top: (@Composable () -> Unit)? = null, onGo: (Dest) -> Unit) {
    val title = if (admin) "Admin" else if (short != null) "Me" else "Manage"
    // The short menu holds what belongs to the person's choice; everything else is one tap away and stays open while the page is.
    var all by rememberSaveable { mutableStateOf(false) }
    // Grouped by what a person wants to do, not one long list.
    val whole = if (admin) listOf(
        "Right now" to listOf(
            Door("Live", "Tokens, calls, connections and machines, this second", Dest.Live.icon, Dest.Live),
            Door("Telemetry", "Graphics cards, models, machine and group, with graphs", Dest.Telemetry.icon, Dest.Telemetry),
            Door("All conversations", "Every chat, route and agent that runs here", Dest.AllConversations.icon, Dest.AllConversations),
            Door("Log", "What the tetnic wrote down, newest first", Dest.Log.icon, Dest.Log)),
        "Who may do what" to listOf(
            Door("All access keys", "Who uses what, with which rights", Dest.AllKeys.icon, Dest.AllKeys),
            Door("Phones", "Which phones may administer", Dest.Phones.icon, Dest.Phones),
            Door("Developer keys", "What each may sign and install, here and in the group", Dest.DevKeys.icon, Dest.DevKeys),
            Door("Models and routes", "Who can answer here, and the tetnics it knows", Dest.Routes.icon, Dest.Routes)),
    ) else listOf(
        "My tetnics and keys" to listOf(
            Door("Connect a tetnic", "Scan its code once, the app does the rest", TetIcons.Scan, Dest.Bootstrap),
            Door("My tetnics", "The groups this phone knows, and its access keys", TetIcons.Node, Dest.Tetnics),
            Door("Access keys", "Your keys on this tetnic, and new ones", Dest.Keys.icon, Dest.Keys),
            Door("Sign in to a portal", "Approve a login on another screen", TetIcons.Finger, Dest.Login)),
        "What happens" to listOf(
            Door("Usage", "Tokens and calls of your keys, with graphs", Dest.Usage.icon, Dest.Usage),
            Door("Research", "Deep thinking, blockchain memory and AI consensus", Dest.Research.icon, Dest.Research),
            Door("Conversations", "Your chats, routes and agents that run here", Dest.Conversations.icon, Dest.Conversations),
            Door("Messages", "What you wrote to conversations, and if it was read", Dest.Messages.icon, Dest.Messages),
            Door("Agents", "Give an agent a task and watch it work", TetIcons.Play, Dest.Playground),
            Door("Memories", "What you, your agents and the group wrote down", TetIcons.Memory, Dest.Memories),
            Door("Blockchain", "The blocks of the group, what is in them and who signed", Dest.Chain.icon, Dest.Chain),
            Door("Decisions", "What the group decided, newest first", Dest.Decisions.icon, Dest.Decisions)),
        "More" to listOf(
            Door("Exchanges", "Add one that is not part of your tetnics", TetIcons.Node, Dest.Venues),
            Door("About", "This app, and the licences of its fonts", TetIcons.Doc, Dest.About)),
    )
    // The main pages are tabs of somebody else's choice: here they are doors, so that no choice loses a page.
    val main = listOf(
        Door("Home", "Your money and your machines at a glance", Dest.Home.icon, Dest.Home),
        Door("Chat", "Talk to your AI, and to people", Dest.Chat.icon, Dest.Chat),
        Door("Wallet", "Receive, send, and what you have", Dest.Wallet.icon, Dest.Wallet),
        Door("Markets", "Prices, buying and selling", Dest.Markets.icon, Dest.Markets),
        Door("Admin", "Is everything running, and who has access", Dest.Admin.icon, Dest.Admin))
    val groups = if (admin || short == null) whole else shortGroups(short, main, whole, all, rights)
    // Unfolded, the list stands beside the page it opens.
    if (beside) Column(modifier.verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = Tet.Ink, style = Type.page, modifier = Modifier.padding(bottom = 4.dp))
        if (!admin) top?.invoke()
        groups.forEach { (name, doors) ->
            Section(name, Modifier.padding(start = 6.dp, bottom = 2.dp).then(mark(name, doors)))
            doors.forEach { d ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (d.to == open) Tet.CardHi else Color.Transparent).clickable { onGo(d.to) }.padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(d.icon)
                    Text(d.title, color = if (d.to == open) Tet.Green else Tet.Ink, style = Type.h, maxLines = 2)
                }
            }
        }
        if (!admin) Choice(persona, short != null, all, onPersona) { all = !all }
    } else Column(modifier.verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = Tet.Ink, style = Type.page)
        if (!admin) top?.invoke()
        // Side by side where there is room for two.
        Tiles(groups.map { (name, doors) -> { mod: Modifier -> Column(mod, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Section(name)
            RowsCard(doors, mark(name, doors)) { d -> DoorRow(d.icon, d.title, d.below) { onGo(d.to) } }
        } } }, least = 330, most = 2)
        if (!admin) Choice(persona, short != null, all, onPersona) { all = !all }
    }
}

/** The groups of the short menu, and below them, when asked for, every page that is not in it. */
private fun shortGroups(short: List<Dest>, main: List<Door>, whole: List<Pair<String, List<Door>>>, all: Boolean, rights: Rights?): List<Pair<String, List<Door>>> {
    val doors = (main + whole.flatMap { it.second }).associateBy { it.to }
    val first = "My tetnics and keys" to short.filter { it in Persona.ALWAYS }.mapNotNull { doors[it] }
    val mine = "Also for you" to short.filter { it !in Persona.ALWAYS }.mapNotNull { doors[it] }
    if (!all) return listOf(first, mine).filter { it.second.isNotEmpty() }
    return listOf("Main pages" to main.filter { Persona.allowed(it.to, rights) }) + whole
}

/** What the person chose, and the way to the rest. */
@Composable
private fun Choice(persona: Persona?, short: Boolean, all: Boolean, onPersona: () -> Unit, onAll: () -> Unit) {
    Section("How I use this app")
    RowsCard(listOfNotNull(true, false.takeIf { short })) { choice ->
        if (choice) DoorRow(TetIcons.Manage, persona?.label ?: "Choose", "Change what stands in front", onClick = onPersona)
        else DoorRow(TetIcons.Doc, if (all) "Fewer pages" else "All pages", if (all) "Back to the short list" else "Everything this app can do", onClick = onAll)
    }
}

/** The tour speaks only about groups it knows. */
@Composable
private fun mark(group: String, doors: List<Door>): Modifier =
    if (tourId(group) == "group") Modifier else Modifier.tour(tourId(group), says = doors.joinToString("; ") { it.title })

/** Jag's tour step for a group of doors (Claude's job of 2026-12-19): one step per group on this page. */
private fun tourId(group: String) = when (group) {
    "My tetnics and keys" -> "tetnics"
    "What happens" -> "happens"
    "More" -> "more"
    "Right now" -> "now"
    "Who may do what" -> "who"
    else -> "group"
}

private class Door(val title: String, val below: String, val icon: ImageVector, val to: Dest)
