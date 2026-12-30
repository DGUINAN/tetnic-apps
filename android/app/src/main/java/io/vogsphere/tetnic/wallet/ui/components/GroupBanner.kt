package io.vogsphere.tetnic.wallet.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.data.publicPage
import io.vogsphere.tetnic.wallet.data.rootPrefix
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.GroupFace
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.TokenGrant
import kotlinx.coroutines.delay

/**
 * Which group the phone is connected to. It appears when the machine has proved that it belongs to the group; the logo is the one the group registered, and
 * the drawn emblem stands for a group without one.
 */
@Composable
fun GroupBanner(entry: TetnicEntry?, modifier: Modifier = Modifier) {
    val face = load(entry?.url, entry?.keychainRoot) { entry?.let { GroupFace.at(it.url, it.keychainRoot, ::publicPage) } }.value ?: return
    Row(modifier.fillMaxWidth().background(Tet.AccentSoft, RoundedCornerShape(18.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        GroupLogo(face)
        Column(Modifier.weight(1f)) {
            Text(face.name, color = Tet.Ink, style = Type.head, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (face.numbers.isNotBlank()) Text(face.numbers, color = Tet.Muted, style = Type.small)
            Text("connected through ${TokenGrant.hostShortName(entry!!.url)}", color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun GroupLogo(face: GroupFace, side: Int = 64) {
    val logo = remember(face) { face.logo?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap() }
    if (logo != null) Image(logo, "Logo of ${face.name}", Modifier.size(side.dp).clip(RoundedCornerShape((side / 4).dp))) else GroupEmblem(Modifier.size((if (side >= 64) 52 else side).dp))
}

/** Where the person is: read once for the bar on top and for the title, again when another tetnic is chosen or the person asks. */
@Composable
fun groupAt(entry: TetnicEntry?, asked: Int): Loaded<Told> =
    load(entry?.url, entry?.keychainRoot, asked) { entry?.let { Told(GroupFace.at(it.url, it.keychainRoot, ::publicPage)) } ?: Told(null) }

/** How long the title stays when the person did not ask for it. */
private const val TITLE_MS = 6_000L

/** The answer of a tetnic about its group; [face] is null when it did not prove which group it belongs to. */
class Told(val face: GroupFace?)

/**
 * The title that hovers over the page when the person arrives at another group. It goes by itself
 * or with a tap. Another tetnic of the same group is the same place, so nothing comes up. [asked] counts the times the person asked in
 * the menu: then it stays until it is tapped, and says so when there is no answer.
 *
 * Anybody may register any name, so the beginning of the group's own hash stands below it, as in the list of tetnics.
 */
@Composable
fun GroupTitle(entry: TetnicEntry?, told: Loaded<Told>, asked: Int, modifier: Modifier = Modifier) {
    val face = told.value?.face
    // Kept over folding and turning: those are no arrival.
    var greeted by rememberSaveable { mutableStateOf("") }
    var answered by rememberSaveable { mutableStateOf(0) }
    var open by remember { mutableStateOf(false) }
    // What stands in the card while it fades out: the page behind it may be at another tetnic already.
    var shown by remember { mutableStateOf<GroupFace?>(null) }
    var below by remember { mutableStateOf("") }
    LaunchedEffect(entry?.id) { open = false }
    LaunchedEffect(face, told.value, told.error, asked) {
        if (entry == null) return@LaunchedEffect
        val wanted = asked > answered
        if (face == null) {
            if (wanted && (told.value != null || told.error != null)) {
                shown = null; answered = asked; open = true
                below = if (told.value != null) "This tetnic did not prove which group it belongs to." else "This tetnic does not answer now."
            }
            return@LaunchedEffect
        }
        if (!wanted && greeted == entry.keychainRoot) return@LaunchedEffect
        shown = face; below = "group ${rootPrefix(entry.keychainRoot)} \u00b7 through ${TokenGrant.hostShortName(entry.url)}"
        greeted = entry.keychainRoot; answered = asked; open = true
        if (!wanted) { delay(TITLE_MS); open = false }
    }
    AnimatedVisibility(open, modifier, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }) {
        val shape = RoundedCornerShape(20.dp)
        Row(Modifier.widthIn(max = 520.dp).fillMaxWidth().shadow(18.dp, shape).background(Tet.CardHi, shape).border(1.dp, Tet.Green, shape).clip(shape)
            .clickable(onClickLabel = "Close") { open = false }.semantics { liveRegion = LiveRegionMode.Polite }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val f = shown
            if (f != null) GroupLogo(f) else GroupEmblem(Modifier.size(52.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("You are at", color = Tet.Green, style = Type.small)
                Text(f?.name ?: entry?.tokenLabel?.ifBlank { null } ?: "A tetnic", color = Tet.Ink, style = Type.head, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!f?.description.isNullOrBlank()) Text(f!!.description, color = Tet.Ink, style = Type.body, maxLines = 4, overflow = TextOverflow.Ellipsis)
                if (!f?.numbers.isNullOrBlank()) Text(f!!.numbers, color = Tet.Muted, style = Type.small)
                Text(below, color = Tet.Muted, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
