package io.vogsphere.tetnic.wallet.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.vogsphere.tetnic.wallet.data.TetnicsState
import io.vogsphere.tetnic.wallet.ui.components.GroupEmblem
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.theme.Tet

/**
 * First-run onboarding: shown by [io.vogsphere.tetnic.wallet.ui.AppShell]
 * when the user has saved no tetnic of their own, so a fresh install is guided instead of landing on an empty
 * app with sample data. The pre-seeded anchor is shown here set as the DEFAULT tetnic.
 *
 * The primary action is [TetnicsState.dismissWelcome] — continuing with the default anchor tetnic enters the
 * app. The anchor row itself is a label, not a control, so the continue button is the
 * discoverable way in (Prax, 2026-12-15). The add paths are the shared [AddTetnic] component kept as the manual
 * fallback, rendered secondary so they do not read as the primary action. Adding a tetnic makes it current
 * ([TetnicsState.add]/[TetnicsState.addTetnic] refresh the shared selection), which also clears this screen.
 */
@Composable
fun FirstRunScreen(tetnicsState: TetnicsState, context: Context) {
    val ui by tetnicsState.ui.collectAsState()
    var status by remember { mutableStateOf<String?>(null) }
    val defaultTetnic = ui.tetnics.firstOrNull { it.id == ui.selectedTetnicId }
    val defaultLabel = defaultTetnic?.tokenLabel?.ifBlank { "Tetnic" } ?: "Tetnic"

    // MainActivity draws edge to edge, and this page stands outside the frame that keeps clear of the clock.
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        GroupEmblem(Modifier.size(128.dp))
        Spacer(Modifier.height(8.dp))
        Text("Welcome to Tetnic", color = Tet.Ink, style = Type.big.copy(fontSize = 30.sp, lineHeight = 36.sp), textAlign = TextAlign.Center)
        Text(PlainWords.TETNIC + "\n" + PlainWords.GROUP, color = Tet.Ink, style = Type.body, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 380.dp))
        Text("Scan the code of your tetnic once. The app connects and fetches its own access key.", color = Tet.Muted, style = Type.body, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 380.dp))
        status?.let { Text(it, color = Tet.Down, style = Type.small) }
        Spacer(Modifier.height(4.dp))
        AddTetnic(tetnicsState, onStatus = { status = it }, centered = true)
        ui.standIn?.let { Text(it, color = Tet.Warn, style = Type.small, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 380.dp)) }
        if (ui.connect?.busy != true) io.vogsphere.tetnic.wallet.ui.components.GroupBanner(defaultTetnic, Modifier.widthIn(max = 380.dp))
        if (defaultTetnic != null && ui.connect?.busy != true) SoftButton("Look around on $defaultLabel first") { tetnicsState.dismissWelcome() }
    }
}
