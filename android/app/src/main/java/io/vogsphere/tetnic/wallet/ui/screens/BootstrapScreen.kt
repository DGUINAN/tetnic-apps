package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.data.TetnicsState
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet

/** The scan page: opens with the scanner, and goes to Home when the phone is connected. */
@Composable
fun BootstrapScreen(tetnicsState: TetnicsState, onPay: ((String) -> Unit)? = null, onConnected: () -> Unit) {
    val ui by tetnicsState.ui.collectAsState()
    var status by remember { mutableStateOf<String?>(null) }
    // Only a connection made while this page is open leads on from it.
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(ui.connect) {
        val c = ui.connect
        if (c?.busy == true) started = true
        else if (started && c != null && !c.failed) onConnected()
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            status?.let { Text(it, color = Tet.Warn, style = Type.small) }
            Column(Modifier.tour("scan", says = "the camera looks for a code now")) {
                AddTetnic(tetnicsState, onStatus = { status = it }, scanAtOnce = true, onPay = onPay)
            }
        }
    }
}
