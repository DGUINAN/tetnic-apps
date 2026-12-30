package io.vogsphere.tetnic.wallet.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import io.vogsphere.tetnic.wallet.ui.PhoneWallets
import io.vogsphere.tetnic.wallet.ui.components.Fmt
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.Gift
import io.vogsphere.tetnic.wallet.wallet.WalletClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A code with coins that was scanned, pasted, shared or opened as a link. The app shows its page over everything else. */
object GiftLinks {
    var code by mutableStateOf("")
    /** Takes the text if a code with coins is in it. @return whether there was one */
    fun take(text: String?): Boolean = Gift.find(text)?.also { code = it } != null
}

/** What the person reads about how far it is. */
internal fun giftWords(state: String): String = when (state) {
    "paid" -> "The coins are in your wallet."
    "refused" -> "The group could not pay these coins."
    "waiting" -> "They are yours. The coins arrive in a moment."
    else -> "The group is writing it down…"
}

/** One code: what it gives, one button, and then how far it is. */
@Composable
fun GiftScreen(text: String) {
    val activity = LocalContext.current as? FragmentActivity
    val context = LocalContext.current
    val phone = remember { PhoneWallets(context) }
    val code = remember(text) { Gift.parse(text) }
    var host by remember(text) { mutableStateOf<String?>(null) }
    var group by remember(text) { mutableStateOf<String?>(null) }
    var offer by remember(text) { mutableStateOf<Gift.Offer?>(null) }
    var signed by remember(text) { mutableStateOf<String?>(null) }
    var state by remember(text) { mutableStateOf<String?>(null) }
    var said by remember(text) { mutableStateOf<String?>(null) }
    var busy by remember(text) { mutableStateOf(false) }
    var again by remember(text) { mutableStateOf(0) }
    val go = rememberCoroutineScope()
    fun close() { GiftLinks.code = "" }
    BackHandler(enabled = !busy) { close() }

    LaunchedEffect(text, again) {
        if (code == null || offer != null) return@LaunchedEffect
        busy = true; said = null
        var why = "This group cannot be reached now. Try again."
        for (h in code.hosts) {
            try {
                val (g, o) = withContext(Dispatchers.IO) { Gift.groupOf(h) to Gift.offer(h, code) }
                host = h; group = g; offer = o; break
            } catch (e: CancellationException) { throw e
            } catch (e: Gift.Refused) { why = e.message ?: why
            } catch (e: Exception) { /* the next address */ }
        }
        if (offer == null) said = why
        busy = false
    }
    // Asked with the same signed text, less and less often: it counts once. A door takes only so many questions a minute.
    LaunchedEffect(signed, state != null) {
        val s = signed ?: return@LaunchedEffect; val h = host ?: return@LaunchedEffect
        if (code == null) return@LaunchedEffect
        for (wait in listOf(4, 6, 8, 10, 15, 20, 30, 30, 30, 60, 60)) {
            if (state == null || state == "paid" || state == "refused") return@LaunchedEffect
            delay(wait * 1000L)
            try { state = withContext(Dispatchers.IO) { Gift.send(h, code, s) }.state }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { /* asked again */ }
        }
        if (state != "paid" && state != "refused") said = "It takes longer than usual. Scan the code again later to see how far it is; it counts once."
    }

    val o = offer
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 18.dp, vertical = 8.dp), contentAlignment = Alignment.TopCenter) { Page("Coins for you", "", if (busy) null else ::close) {
        if (code == null) { Text("This code cannot be read. It may need a newer app.", color = Tet.Down, style = Type.small); MainButton("Close", onClick = ::close); return@Page }
        if (o != null) GlowCard(Modifier.fillMaxWidth().widthIn(max = 560.dp)) {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(Fmt.amount(WalletClient.coins(o.each), 9), color = Tet.Ink, style = Type.hero, maxLines = 1)
                Text(if (o.each == 1_000_000_000L) "coin" else "coins", color = Tet.Muted, style = Type.body)
                // What the giver wrote is shown as it is and is never a link.
                code.words.ifBlank { o.note }.takeIf { it.isNotBlank() }?.let { Text(it, color = Tet.Ink, style = Type.body, textAlign = TextAlign.Center) }
            }
        }
        val st = state
        if (st != null) Text(giftWords(st), color = if (st == "refused") Tet.Down else Tet.Ink, style = Type.h)
        said?.let { Text(it, color = if (st == null) Tet.Down else Tet.Muted, style = Type.small) }
        when {
            o == null -> { if (busy) Text("One moment…", color = Tet.Muted, style = Type.small) else MainButton("Try again") { again++ } }
            st != null -> MainButton("Done", icon = TetIcons.Done, onClick = ::close)
            o.status != "open" || o.left <= 0 -> {
                Text(if (o.status == "stopped") "This code was stopped." else "This code is used up.", color = Tet.Muted, style = Type.body)
                Text("Did you take it before? Then the coins are in your wallet.", color = Tet.Muted, style = Type.small)
                SoftButton("Close", onClick = ::close)
            }
            else -> {
                val name = group?.let { g -> runCatching { phone.nameIn(g) }.getOrNull() }
                Text(if (name != null) "They go into your wallet \"$name\" on this phone." else "A wallet is made for them on this phone. Its recovery words are in the wallet.", color = Tet.Muted, style = Type.small)
                MainButton(if (busy) "One moment…" else "Take the coins", Modifier.widthIn(max = 560.dp).fillMaxWidth(), icon = TetIcons.Finger, enabled = !busy && activity != null) {
                    busy = true; said = null
                    go.launch {
                        try {
                            val s = signed ?: phone.take(activity!!, group!!, code, System.currentTimeMillis()).also { signed = it }
                            state = withContext(Dispatchers.IO) { Gift.send(host!!, code, s) }.state
                        } catch (e: CancellationException) { throw e
                        } catch (e: Gift.Refused) { said = e.message; if (e.status == 409) signed = null
                        } catch (e: java.io.IOException) { said = "No answer. Try again: it counts only once."
                        } catch (e: Exception) { said = trouble(e) }
                        busy = false
                    }
                }
            }
        }
    } }
}
