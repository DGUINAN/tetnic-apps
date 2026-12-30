package io.vogsphere.tetnic.wallet.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import io.vogsphere.tetnic.wallet.ui.PhoneUnlock
import io.vogsphere.tetnic.wallet.ui.UnlockDeclinedException
import io.vogsphere.tetnic.wallet.ui.UnlockNotSetupException
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.Section
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.Waiting
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.DevKey
import io.vogsphere.tetnic.wallet.wallet.DevKeys
import io.vogsphere.tetnic.wallet.wallet.DevRight
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The developer keys of a tetnic and what each may do. The list has the keys this tetnic stores and the others the chain knows. One right is a setting of this tetnic
 * alone (sign with the key here); two are decided for the whole group and written on the chain (sign blockchain memories,
 * install towels). Every change asks for the phone's unlock first. Unfolded, the list stands beside the key that was chosen.
 */
@Composable
fun DevKeysScreen(entry: TetnicEntry, wide: Boolean, onBack: (() -> Unit)?) {
    // A change that is decided by the group is answered when the group has decided: longer than a read.
    val ask = remember(entry.id, entry.token) { AdminClient(entry.url, entry.token, 30_000) }
    var turn by remember { mutableStateOf(0) }
    var picked by rememberSaveable(entry.id) { mutableStateOf<String?>(null) }
    // The answer to a change is the key as it is afterwards: shown at once, before the list is read again.
    var changed by remember(entry.id) { mutableStateOf<Map<String, DevKey>>(emptyMap()) }
    val got = load(entry.id, entry.token, turn) { ask.devKeys() }
    var last by remember(entry.id) { mutableStateOf<List<DevKey>?>(null) }
    got.value?.let { if (it !== last) { last = it; changed = emptyMap() } }
    val all = last?.map { changed[it.id] ?: it }
    val one = all?.firstOrNull { it.id == picked } ?: if (wide) all?.firstOrNull() else null

    val list: @Composable (Modifier) -> Unit = { room -> Box(room) { Page("Developer keys", entry.tokenLabel, onBack) {
        Text("A developer key signs towels and blockchain memories. Here is what each key may do, on this tetnic and in the group.", color = Tet.Muted, style = Type.small)
        if (all == null) Waiting(got, "the developer keys")
        else if (all.isEmpty()) Text("This tetnic stores no developer key, and the chain knows none.", color = Tet.Muted, style = Type.small)
        else RowsCard(all, Modifier.tour("list", says = "${all.size} keys: " + all.joinToString("; ") { it.title }.take(160))) { k ->
            Row(Modifier.fillMaxWidth().clickable { picked = k.id }.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconChip(TetIcons.Key, if (k.id == one?.id && wide) Tet.Lime else if (k.stored) Tet.Green else Tet.Muted)
                Column(Modifier.weight(1f)) {
                    Text(k.title, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(DevKeys.whereWords(k), color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(DevKeys.rightsWords(k), color = if (k.sign || k.memories || k.towels) Tet.Green else Tet.Faint, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(TetIcons.Right, null, tint = Tet.Muted, modifier = Modifier.size(20.dp))
            }
        }
    } } }

    if (wide) Row(Modifier.fillMaxSize()) {
        list(Modifier.weight(1f).fillMaxHeight())
        Box(Modifier.padding(horizontal = 18.dp).width(1.dp).fillMaxHeight().background(Tet.Line))
        if (one == null) Box(Modifier.weight(1.25f).fillMaxHeight(), contentAlignment = Alignment.Center) { Text("Choose a key to see what it may do.", color = Tet.Muted, style = Type.small) }
        else androidx.compose.runtime.key(one.id) { Box(Modifier.weight(1.25f).fillMaxHeight()) { OneDevKey(entry, ask, one, null) { k -> changed = changed + (k.id to k); turn++ } } }
    } else if (one != null) {
        BackHandler { picked = null }
        androidx.compose.runtime.key(one.id) { OneDevKey(entry, ask, one, { picked = null }) { k -> changed = changed + (k.id to k); turn++ } }
    } else list(Modifier.fillMaxSize())
}

@Composable
private fun OneDevKey(entry: TetnicEntry, ask: AdminClient, k: DevKey, onBack: (() -> Unit)?, onChanged: (DevKey) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<DevRight?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }      // the password of the key, to let this tetnic sign with it
    var password by remember { mutableStateOf("") }
    val where = entry.tokenLabel.ifBlank { "this tetnic" }

    fun change(r: DevRight, on: Boolean, pass: String? = null) {
        if (busy != null) return
        busy = r; said = null
        scope.launch {
            said = try {
                val what = (if (on) "Allow: " else "Take away: ") + r.title.replaceFirstChar { it.lowercase() }
                if (!PhoneUnlock.confirm(context as FragmentActivity, what, k.title + if (r.groupWide) ", for the whole group" else ", on $where")) throw UnlockDeclinedException("Nothing was changed.")
                onChanged(withContext(Dispatchers.IO) { ask.setDevRight(k, r, on, pass) }); null
            } catch (e: CancellationException) { throw e
            } catch (e: AdminClient.Refused) { DevKeys.refusal(e.status, e.says)
            } catch (e: UnlockDeclinedException) { "Nothing was changed."
            } catch (e: UnlockNotSetupException) { e.message
            } catch (e: Exception) { DevKeys.refusal(null, null) }
            busy = null
        }
    }

    @Composable
    fun right(r: DevRight, explain: String) {
        val fixed = DevKeys.fixed(k, r)
        val on = DevKeys.has(k, r)
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.title, color = Tet.Ink, style = Type.h)
                Text(fixed ?: if (busy == r) (if (r.groupWide) "The group is deciding…" else "Changing…") else explain, color = Tet.Muted, style = Type.small)
            }
            if (fixed != null) Pill(if (on) "always" else "not here", kind = if (on) PillKind.Ok else PillKind.Quiet)
            else TetSwitch(on) { want -> if (busy == null) { if (DevKeys.needsPassword(r, want)) { password = ""; asking = true } else change(r, want) } }
        }
    }

    Page(k.title, DevKeys.whereWords(k), onBack) {
        said?.let { Text(it, color = Tet.Down, style = Type.small) }
        Section("On $where", Modifier.tour("here", says = "signing with the key on this tetnic"))
        RowsCard(listOf(DevRight.Sign)) { right(it, "This tetnic may sign with the key. Only this tetnic: every member decides for itself. Allowing it takes the key's password once.") }
        Section("For the whole group", Modifier.tour("group"), right = { Pill("on the chain") })
        RowsCard(listOf(DevRight.Memories, DevRight.Towels)) {
            right(it, if (it == DevRight.Memories) "The group takes blockchain memories that this key signed. Decided once for every member."
                else "Written on the chain for every member. Nothing asks for it yet: every key may install towels.")
        }
        k.sinceEpoch?.let { Text("Last decided in block $it" + (if (k.by.isNotBlank()) ", by member ${k.by.take(12)}" else "") + ".", color = Tet.Muted, style = Type.small) }
        Section("The key", Modifier.tour("key", says = "its fingerprint, scope and root key"))
        RowsCard(listOf("Fingerprint" to k.fingerprint, "Scope" to k.scope, "Root key" to k.root)) { (name, value) ->
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Text(name, color = Tet.Muted, style = Type.small)
                Text(value, color = Tet.Ink, style = Type.mono)
            }
        }
    }

    if (asking) AlertDialog(onDismissRequest = { asking = false; password = "" }, containerColor = Tet.CardHi,
        title = { Text("The password of ${k.title}", color = Tet.Ink, style = Type.h) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("$where opens the key with it once, to sign with it from now on. The password is not kept, here or there.", color = Tet.Muted, style = Type.small)
            TetField(password, "Password of the developer key", secret = true, focus = true) { password = it }
        } },
        confirmButton = { MainButton("Allow", small = true, enabled = password.isNotEmpty()) { val p = password; asking = false; password = ""; change(DevRight.Sign, true, p) } },
        dismissButton = { SoftButton("Not now", small = true) { asking = false; password = "" } })
}
