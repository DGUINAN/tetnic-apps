package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.data.KeyChoice
import io.vogsphere.tetnic.wallet.data.TetnicsState
import io.vogsphere.tetnic.wallet.data.keyChoices
import io.vogsphere.tetnic.wallet.data.ownEntryForBuiltIn
import io.vogsphere.tetnic.wallet.ui.TetnicConnect
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.PhoneTokenStore
import io.vogsphere.tetnic.wallet.wallet.Rights
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a person calls the roles of a key. One that may only ask models is a user's; so is one whose tetnic names no roles. */
fun roleNames(r: Rights): List<String> =
    (listOfNotNull("admin".takeIf { r.admin }) + r.roles.orEmpty().sorted().map { when (it) { "inference" -> "user"; "memory:submit" -> "memories"; else -> it } })
        .distinct().ifEmpty { listOf("user") }

private fun colorOf(role: String): Color = when (role) { "admin" -> Tet.Warn; "exchange" -> Tet.Teal; "user" -> Tet.Green; "messaging" -> Tet.Lime; else -> Tet.Muted }

/** A role as a small filled badge. */
@Composable
fun RoleBadge(role: String) = colorOf(role).let { c ->
    Text(role, color = c, style = Type.tiny, maxLines = 1, modifier = Modifier.background(c.copy(alpha = 0.16f), CircleShape).border(1.dp, c.copy(alpha = 0.55f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp))
}

/**
 * The user should never see a dead screen. Every other key of this phone for
 * this group is tried at the tetnic it belongs to, and those that work are offered. A tetnic keeps only a fingerprint of a key,
 * so keys on other devices cannot be used from here; a phone that is paired makes a new one. [valid]: the key is good, but may not do this.
 */
@Composable
fun OtherKeys(state: TetnicsState, tetnics: List<TetnicEntry>, entry: TetnicEntry, valid: Boolean, modifier: Modifier = Modifier, onScan: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var line by remember { mutableStateOf<String?>(null) }
    val choices = keyChoices(tetnics, entry)
    val working by produceState<List<Pair<KeyChoice, Rights>>?>(null, choices) {
        value = withContext(Dispatchers.IO) { choices.map { c -> async { runCatching { c to AdminClient(c.entry.url, c.token, 8_000).rights() }.getOrNull() } }.awaitAll().filterNotNull() }
    }
    val paired by produceState(false, entry.url) {
        value = withContext(Dispatchers.IO) { runCatching { PhoneTokenStore(context).get(entry.url) != null }.getOrDefault(false) }
    }
    val name = entry.tokenLabel.ifBlank { "this tetnic" }
    GlowCard(modifier.fillMaxWidth()) {
        Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (entry.token.isBlank()) "No access key for $name yet" else if (valid) "This key may not do that" else "$name does not take this key any more", color = Tet.Ink, style = Type.head)
            val list = working
            Text(when {
                list == null -> "Looking at your other keys…"
                list.isNotEmpty() -> "Choose the key to go on with."
                paired -> "There is no other working key on this phone. It can make a new one."
                else -> "There is no other working key on this phone. Scan a code of $name to get one."
            }, color = Tet.Muted, style = Type.small)
            list.orEmpty().forEach { (c, r) ->
                Column(Modifier.fillMaxWidth().background(Tet.CardHi, androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).clickable(role = Role.Button) { state.use(c) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(r.label.ifBlank { c.entry.tokenLabel.ifBlank { "A key" } } + if (c.entry.id != entry.id) ", at ${c.entry.tokenLabel}" else "", color = Tet.Ink, style = Type.h, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { roleNames(r).take(4).forEach { RoleBadge(it) } }
                }
            }
            line?.let { Text(it, color = Tet.Down, style = Type.small) }
            if (list != null) {
                if (paired) {
                    val make: () -> Unit = {
                        val activity = TetnicConnect.findFragmentActivity(context)
                        if (activity == null) line = "Please close the app, open it again and try once more."
                        else { busy = true; line = null; scope.launch {
                            try {
                                val token = TetnicConnect.grantKeyOnly(context, activity, entry.url) { }
                                if (entry.isAnchor) state.add(ownEntryForBuiltIn(entry, token, "tetnic-${System.currentTimeMillis()}")) else state.setToken(entry.id, token)
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { line = e.message ?: "It did not work. Try again." }
                            finally { busy = false }
                        } }
                    }
                    if (list.isEmpty()) MainButton(if (busy) "Making it…" else "Make a new key", icon = TetIcons.Finger, enabled = !busy, onClick = make)
                    else if (!valid) SoftButton(if (busy) "Making it…" else "Make a new key", icon = TetIcons.Finger, small = true, enabled = !busy, onClick = make)
                }
                if (!paired || line != null) SoftButton("Scan a code", icon = TetIcons.Scan, small = true, onClick = onScan)
            }
        }
    }
}
