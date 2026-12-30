package io.vogsphere.tetnic.wallet.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What a page read from a tetnic: the last good answer, and why the newest one did not come. */
data class Loaded<T>(val value: T? = null, val error: String? = null)

fun plainError(e: Exception): String = when ((e as? AdminClient.Refused)?.status) {
    401 -> "This access key is not valid on this tetnic any more."
    403 -> "This access key may not see that."
    404 -> "This tetnic does not offer that yet."
    null -> "This tetnic cannot be reached."
    else -> "This tetnic could not answer that."
}

/** A page was told no: the frame of the app then offers the other keys of this phone, so that nobody stands before a dead page. */
object KeyTrouble {
    var count by mutableStateOf(0); private set
    var lacks by mutableStateOf(false)
    /** [status] 401: the key is not valid; 403: it is, but may not do this. */
    fun tell(status: Int?) { if (status == 401) count++ else if (status == 403) lacks = true }
}

/** Reads when the page opens and whenever one of [keys] changes; again every [everyMs] while somebody looks at it. */
@Composable
fun <T> load(vararg keys: Any?, everyMs: Long = 0, read: () -> T): Loaded<T> {
    var got by remember(*keys) { mutableStateOf(Loaded<T>()) }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(*keys) {
        life.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                got = try { Loaded(withContext(Dispatchers.IO) { read() }) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    if (got.value == null && got.error == null) KeyTrouble.tell((e as? AdminClient.Refused)?.status)
                    got.copy(error = plainError(e)) }
                if (everyMs > 0) delay(everyMs)
            } while (everyMs > 0)
        }
    }
    return got
}

/** A page that scrolls, with its name on top. */
@Composable
fun Page(title: String, below: String = "", onBack: (() -> Unit)? = null, right: @Composable () -> Unit = {}, content: @Composable () -> Unit) =
    // On a tablet a page does not stretch over the whole screen: cards and lines stay readable.
    Column(Modifier.widthIn(max = io.vogsphere.tetnic.wallet.ui.PAGE_MOST.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHead(title, below, onBack) { right() }
        content()
    }

/** Says that something is still being read, or why it is not there. */
@Composable
fun Waiting(x: Loaded<*>, what: String) {
    if (x.error != null) Text(x.error, color = Tet.Down, style = Type.small)
    else if (x.value == null) Text("Reading $what…", color = Tet.Muted, style = Type.small)
}

/** Cards side by side where there is room for [least] each, else one below the other. */
@Composable
fun Tiles(tiles: List<@Composable (Modifier) -> Unit>, least: Int = 250, most: Int = 3) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val n = (maxWidth.value / least).toInt().coerceIn(1, most)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(n).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { it(Modifier.weight(1f)) }
                repeat(n - row.size) { androidx.compose.foundation.layout.Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** "3 min ago"; nothing for a time that never was. */
fun ago(at: Long, now: Long = System.currentTimeMillis()): String = when {
    at <= 0 -> "never"
    now - at < 60_000 -> "just now"
    now - at < 3_600_000 -> "${(now - at) / 60_000} min ago"
    now - at < 86_400_000 -> "${(now - at) / 3_600_000} h ago"
    else -> java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.US).format(java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()))
}
