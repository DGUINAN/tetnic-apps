package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.data.TetnicsState
import io.vogsphere.tetnic.wallet.data.ownEntryForBuiltIn
import io.vogsphere.tetnic.wallet.ui.TetnicConnect
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.PhoneTokenStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * This phone is an administrator of the chosen tetnic (it holds that tetnic's phone pass from an admin code) but the
 * key it uses there has no administrator right, so the Admin pages are hidden. Say so at the top of Manage, with one
 * button that fetches a key with the right (confirmed with the finger, as every key).
 */
@Composable
fun AdminHint(tetnicsState: TetnicsState, entry: TetnicEntry?, keyIsAdmin: Boolean?) {
    val context = LocalContext.current
    if (entry == null || keyIsAdmin != false) return
    val adminPhone by produceState(false, entry.url) {
        value = withContext(Dispatchers.IO) { runCatching { PhoneTokenStore(context).get(entry.url) != null }.getOrDefault(false) }
    }
    if (!adminPhone) return
    var busy by remember { mutableStateOf(false) }
    var line by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val name = entry.tokenLabel.ifBlank { "this tetnic" }
    GlowCard(Modifier.fillMaxWidth().tour("adminhint", says = "You are an administrator of $name, this key does not open the Admin pages")) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("You are an administrator of $name", color = Tet.Ink, style = Type.head)
            Text("The key this phone uses there does not open the Admin pages yet (telemetry, live, all keys).", color = Tet.Muted, style = Type.small)
            line?.let { Text(it, color = Tet.Down, style = Type.small) }
            MainButton(if (busy) "Getting it…" else "Show the Admin pages", icon = TetIcons.Finger, enabled = !busy) {
                val activity = TetnicConnect.findFragmentActivity(context)
                if (activity == null) { line = "Please close the app, open it again and try once more."; return@MainButton }
                busy = true; line = null
                scope.launch {
                    try {
                        val token = TetnicConnect.grantKeyOnly(context, activity, entry.url, admin = true) { }
                        if (entry.isAnchor) tetnicsState.add(ownEntryForBuiltIn(entry, token, "tetnic-${System.currentTimeMillis()}"))
                        else tetnicsState.setToken(entry.id, token)
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { line = e.message ?: "It did not work. Try again." }
                    finally { busy = false }
                }
            }
        }
    }
}
