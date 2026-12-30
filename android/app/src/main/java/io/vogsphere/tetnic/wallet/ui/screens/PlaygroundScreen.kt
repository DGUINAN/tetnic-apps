package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.outlined.Dns
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.Tiles
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.viewmodel.compose.viewModel
import io.vogsphere.tetnic.wallet.data.TetnicsState
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.ChatClient
import io.vogsphere.tetnic.wallet.wallet.PlaygroundClient
import io.vogsphere.tetnic.wallet.wallet.PlaygroundResident
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Agents that go on working when the app is closed (the prototype's "Running"). They live on the chosen tetnic and belong to
 * the access key of this phone.
 *
 * Two rules of the server (Prax, 2026-12-15): an ended one stays in the list with the state TERMINATED, and `sessionNumber` is
 * 0 for every one of them, so the session id tells them apart.
 */
@Composable
fun PlaygroundScreen(tetnicsState: TetnicsState = viewModel()) {
    val ui by tetnicsState.ui.collectAsState()
    val scope = rememberCoroutineScope()
    val tetnic = ui.tetnics.firstOrNull { it.id == ui.selectedTetnicId }
    var all by remember { mutableStateOf<List<PlaygroundResident>>(emptyList()) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    var model by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var ending by remember { mutableStateOf<String?>(null) }

    /** One piece of work with the tetnic; what went wrong is said in [failed]. */
    fun work(failed: String, what: suspend (PlaygroundClient) -> Unit) {
        val t = tetnic ?: return
        scope.launch {
            busy = true; error = null
            try { what(PlaygroundClient(t.url, t.token)) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = failed }
            finally { busy = false }
        }
    }
    suspend fun read(pg: PlaygroundClient) { all = withContext(Dispatchers.IO) { pg.list() } }

    LaunchedEffect(ui.selectedTetnicId) {
        all = emptyList(); models = emptyList(); starting = false
        if (tetnic == null || tetnic.token.isBlank()) return@LaunchedEffect
        work("The agents of this tetnic cannot be read now.") { pg ->
            read(pg)
            models = withContext(Dispatchers.IO) { ChatClient(tetnic.url, tetnic.token).models() }
            model = models.firstOrNull().orEmpty()
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Agents", color = Tet.Ink, style = Type.page, modifier = Modifier.weight(1f))
            if (models.isNotEmpty() && !starting) MainButton("New", Modifier.tour("new", says = "${models.size} models to choose from"), icon = TetIcons.Plus, small = true, enabled = !busy) { starting = true; name = "" }
        }
        Text(if (tetnic?.token.isNullOrBlank()) "Agents belong to an access key. This phone has none for this tetnic yet." else "They go on working when you close the app.", color = Tet.Muted, style = Type.small)
        error?.let { Text(it, color = Tet.Down, style = Type.small) }

        if (starting) GlowCard(Modifier.fillMaxWidth().tour("start", says = "a name, a model, then Start")) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("New agent", color = Tet.Ink, style = Type.h)
                TetField(name, "What shall it be called?") { name = it }
                Text("Model", color = Tet.Muted, style = Type.small)
                models.forEach { m -> SoftButton(m, small = true, fill = if (m == model) Tet.AccentSoft else Tet.CardHi, color = if (m == model) Tet.Green else Tet.Ink) { model = m } }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MainButton("Start", enabled = !busy && name.isNotBlank() && model.isNotBlank()) {
                        work("It could not be started.") { pg -> withContext(Dispatchers.IO) { pg.park(model, name.trim()) }; starting = false; read(pg) }
                    }
                    SoftButton("Cancel") { starting = false }
                }
            }
        }

        val (ended, running) = all.partition { it.state == "TERMINATED" }
        if (all.isEmpty()) Text(if (busy) "Reading…" else if (tetnic?.token.isNullOrBlank()) "" else "No agent is running.", color = Tet.Muted, style = Type.small)
        val where = tetnic?.tokenLabel.orEmpty().ifBlank { "this tetnic" }
        Column(Modifier.tour("running", says = running.joinToString("; ") { it.name.ifBlank { it.sessionId } }.take(160))) {
        // The one that worked last is the lit card, as in the prototype; unfolded they stand two in a row.
        Tiles(running.mapIndexed { i, r -> { m: Modifier ->
            val inside: @Composable () -> Unit = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(TetIcons.Play)
                    Column(Modifier.weight(1f)) {
                        Text(r.name.ifBlank { r.sessionId }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(r.model, ago(r.lastActivityUtc, System.currentTimeMillis())).filter { it.isNotBlank() }.joinToString(", "), color = Tet.Muted, style = Type.small)
                    }
                    if (r.state.isNotBlank()) Pill(r.state.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }, kind = PillKind.Ok)
                }
                since(r.givenLifeUtc)?.let { Text("Started $it", color = Tet.Ink, style = Type.body) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Pill("Lives on $where", Modifier.weight(1f, fill = false).padding(end = 10.dp), icon = TetIcons.Server)
                    if (ending != r.sessionId) SoftButton("End", Modifier.tour("end"), color = Tet.Down, enabled = !busy) { ending = r.sessionId }
                }
                if (ending == r.sessionId) {
                    Text("End it for good? It stops answering. What was said stays on the tetnic.", color = Tet.Ink, style = Type.small)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SoftButton("End it", color = Tet.Down, fill = Tet.BadSoft, enabled = !busy) {
                            work("It could not be ended.") { pg -> withContext(Dispatchers.IO) { pg.unpark(r.sessionId) }; ending = null; read(pg) }
                        }
                        SoftButton("Keep it") { ending = null }
                    }
                }
            } }
            if (i == 0) GlowCard(m.fillMaxWidth()) { inside() } else QuietCard(m.fillMaxWidth()) { inside() }
        } }, least = 300, most = 2)
        }
        if (ended.isNotEmpty()) {
            Text("Ended", color = Tet.Muted, style = Type.small, modifier = Modifier.padding(top = 6.dp))
            RowsCard(ended.take(20), Modifier.tour("ended", says = "${ended.size} ended, newest first")) { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 13.dp)) {
                    Text(r.name.ifBlank { r.sessionId }, color = Tet.Muted, style = Type.h, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(ago(r.lastActivityUtc, System.currentTimeMillis()), color = Tet.Muted, style = Type.small)
                }
            }
        }
    }
}

/** "active 12 min ago" from the tetnic's time in milliseconds; nothing when it says none. */
internal fun ago(utc: String, now: Long): String {
    val t = utc.toLongOrNull() ?: runCatching { java.time.Instant.parse(utc).toEpochMilli() }.getOrNull() ?: return ""
    if (t <= 0) return ""
    val min = (now - t) / 60_000
    return when { min < 1 -> "active now"; min < 60 -> "active $min min ago"; min < 48 * 60 -> "active ${min / 60} h ago"; else -> "active ${min / 1440} days ago" }
}

/** When the tetnic gave it life, on the clock of this phone; nothing when it says none. */
internal fun since(utc: String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String? {
    val t = utc.toLongOrNull() ?: runCatching { java.time.Instant.parse(utc).toEpochMilli() }.getOrNull() ?: return null
    return if (t <= 0) null else java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm", java.util.Locale.US).format(java.time.Instant.ofEpochMilli(t).atZone(zone))
}
