package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.data.TetnicsState
import io.vogsphere.tetnic.wallet.data.groupTetnics
import io.vogsphere.tetnic.wallet.data.ownEntryForBuiltIn
import io.vogsphere.tetnic.wallet.data.rootPrefix
import io.vogsphere.tetnic.wallet.ui.TetnicConnect
import io.vogsphere.tetnic.wallet.ui.components.GroupEmblem
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The dedicated Tetnics screen (Claude, #3, 2026-12-15): the saved tetnics grouped by keychain, select and
 * remove. The add flow is the shared [AddTetnic] component — the same one the first-run screen uses (Claude,
 * 2026-12-15) — so the two cannot drift. One shared selection ([TetnicsState]) drives the top bar and
 * ChatScreen.
 */
@Composable
fun TetnicsScreen(tetnicsState: TetnicsState, context: Context) {
    val ui by tetnicsState.ui.collectAsState()
    val groups = groupTetnics(ui.tetnics)
    var status by remember { mutableStateOf<String?>(null) }
    // Usage detail (Claude, usage-1216): a row's "Usage" opens this tetnic's token-usage view in place
    // of the list; the token is read only to make the request — storage/encryption is untouched.
    var usageEntry by remember { mutableStateOf<TetnicEntry?>(null) }
    // "Get an access key" (Claude, 2026-12-17, point 4) and rename (point 5). While one key is being
    // fetched the other rows' buttons wait, so two key requests never cross.
    val scope = rememberCoroutineScope()
    var grantingId by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<TetnicEntry?>(null) }
    var renameLabel by remember { mutableStateOf("") }
    var newKeyFor by remember { mutableStateOf<TetnicEntry?>(null) }
    var me by remember { mutableStateOf("") }
    var admin by remember { mutableStateOf(false) }

    /**
     * Fetch this tetnic's access key with the phone's admin key ([TetnicConnect.grantKeyOnly]) and keep it.
     * A built-in entry is not editable (TetnicsState.setToken ignores anchors): the key is saved into the
     * person's own entry for the same address instead (Claude, 2026-12-17, repair 2), and the built-in row
     * then hides behind it.
     */
    fun grantKey(entry: TetnicEntry, admin: Boolean = false) {
        val activity = TetnicConnect.findFragmentActivity(context)
        if (activity == null) {
            status = "The confirmation needs the app window — close and reopen the app, then try again."
            return
        }
        grantingId = entry.id
        scope.launch {
            try {
                val token = TetnicConnect.grantKeyOnly(context, activity, entry.url, admin) { }
                if (entry.isAnchor) {
                    tetnicsState.add(ownEntryForBuiltIn(entry, token, "tetnic-${System.currentTimeMillis()}"))
                } else {
                    tetnicsState.setToken(entry.id, token)
                }
                status = if (entry.token.isBlank()) "Access key added." else "New access key added."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "The access key could not be fetched. Try again."
            } finally {
                grantingId = null
            }
        }
    }

    if (usageEntry != null) {
        UsageScreen(entry = usageEntry!!, onBack = { usageEntry = null })
        return
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("My tetnics", color = Tet.Ink, style = Type.page)
        Text("The groups this phone knows. The chosen one is used on every page.", color = Tet.Muted, style = Type.small)
        status?.let { Text(it, color = if (it.endsWith("key added.")) Tet.Green else Tet.Warn, style = Type.small) }
        groups.forEachIndexed { gi, group ->
            Text("Group ${rootPrefix(group.keychainRoot)}", color = Tet.Muted, style = Type.small, modifier = Modifier.padding(top = 4.dp).tour(if (gi == 0) "groups" else "groups$gi", says = "${groups.size} groups, this one ${rootPrefix(group.keychainRoot)}"))
            RowsCard(group.entries, Modifier.tour(if (gi == 0) "list" else "list$gi", says = group.entries.joinToString("; ") { it.tokenLabel.ifBlank { "Tetnic" } + if (it.token.isBlank()) " (no access key yet)" else "" }.take(160))) { entry ->
                val chosen = entry.id == ui.selectedTetnicId
                Column(Modifier.fillMaxWidth().clickable { tetnicsState.selectTetnic(entry.id) }.padding(vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        GroupEmblem()
                        Column(Modifier.weight(1f)) {
                            Text(entry.tokenLabel.ifBlank { "Tetnic" }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (entry.token.isBlank()) "no access key yet" else "access key on this phone", color = if (entry.token.isBlank()) Tet.Warn else Tet.Muted, style = Type.small)
                        }
                        if (ui.rights[entry.id]?.admin == true) Pill("Admin", kind = PillKind.Warn)
                        if (chosen) Pill("Chosen", kind = PillKind.Ok)
                    }
                    FlowRow(Modifier.tour("buttons", says = (when {
                        entry.token.isBlank() -> "Get an access key" + if (!entry.isAnchor) ", Rename, Remove" else ""
                        else -> "Usage, New key, Rename, Remove"
                    })), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (entry.token.isBlank()) SoftButton(if (grantingId == entry.id) "Getting it…" else "Get an access key", small = true, enabled = grantingId == null) { grantKey(entry) }
                        else {
                            SoftButton("Usage", small = true) { usageEntry = entry }
                            if (!entry.isAnchor) SoftButton(if (grantingId == entry.id) "Getting it…" else "New key", small = true, enabled = grantingId == null) { me = ui.myName; admin = ui.rights[entry.id]?.admin == true; newKeyFor = entry }
                        }
                        if (!entry.isAnchor) {
                            SoftButton("Rename", small = true) { renameTarget = entry; renameLabel = entry.tokenLabel }
                            SoftButton("Remove", small = true, color = Tet.Down) { tetnicsState.removeTetnic(entry.id) }
                        }
                    }
                }
            }
        }
        Column(Modifier.tour("add", says = "Scan, paste, or type an address")) {
            Text("Add a tetnic", color = Tet.Ink, style = Type.h, modifier = Modifier.padding(top = 8.dp))
            AddTetnic(tetnicsState, onStatus = { status = it })
        }
    }

    newKeyFor?.let { entry ->
        AlertDialog(
            onDismissRequest = { newKeyFor = null },
            confirmButton = { SoftButton("Get it", small = true) { tetnicsState.setMyName(me); newKeyFor = null; grantKey(entry, admin) } },
            dismissButton = { SoftButton("Cancel", small = true) { newKeyFor = null } },
            title = { Text("New key for ${entry.tokenLabel.ifBlank { "this tetnic" }}", color = Tet.Ink, style = Type.h) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Your name goes along with the key, so that the agents there know who is speaking. The app uses the new key from then on.", color = Tet.Muted, style = Type.small)
                    TetField(me, "Your name") { me = it }
                    Row(Modifier.toggleable(admin, role = Role.Switch) { admin = it }, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Administrator rights", color = Tet.Ink, style = Type.h)
                            Text("Shows the Admin pages. Agents you talk to can then change things there in your name too.", color = Tet.Muted, style = Type.small)
                        }
                        TetSwitch(admin) { admin = it }
                    }
                }
            },
        )
    }

    // Rename (Claude, 2026-12-17, point 5): the name is shown under, so four groups are tellable apart.
    renameTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            confirmButton = { SoftButton("Save", small = true) {
                val old = entry.tokenLabel
                tetnicsState.rename(entry.id, renameLabel.trim().ifBlank { old.ifBlank { "Tetnic" } })
                renameTarget = null
            } },
            dismissButton = { SoftButton("Cancel", small = true) { renameTarget = null } },
            title = { Text("Rename", color = Tet.Ink, style = Type.h) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("The name this tetnic is shown under.", color = Tet.Muted, style = Type.small)
                    TetField(renameLabel, "Name") { renameLabel = it }
                }
            },
        )
    }
}
