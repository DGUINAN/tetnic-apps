package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.BuildConfig
import io.vogsphere.tetnic.wallet.R
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet

/**
 * Version 9 (Claude, 2026-12-16): the About page under Manage. The app bundles two fonts — Manrope and
 * JetBrains Mono — both under the SIL Open Font License 1.1; their notices and the licence text live in
 * res/raw/font_licenses.txt and are shown here verbatim. Reached from a Manage row and left again through
 * the bottom bar, like the other Manage destinations.
 */
@Composable
fun AboutScreen() {
    val context = LocalContext.current
    val licences = remember {
        context.resources.openRawResource(R.raw.font_licenses).bufferedReader().use { it.readText() }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("About", color = Tet.Ink, style = Type.page)
        QuietCard(Modifier.fillMaxWidth().tour("version", says = "Tetnic version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")) {
            Text("Tetnic", color = Tet.Ink, style = Type.h)
            Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = Tet.Muted, style = Type.small)
        }
        Column(Modifier.tour("selftest", says = "the wallet layer of this build, tested on this phone")) { SelfTestCard() }
        Text("Licences of the fonts", color = Tet.Ink, style = Type.h, modifier = Modifier.padding(top = 8.dp))
        QuietCard(Modifier.fillMaxWidth().tour("licences", says = "the fonts and their licences")) { Text(reflowLicences(licences), color = Tet.Muted, style = Type.small) }
    }
}

/**
 * Claude, 2026-12-17: the licence file hard-wraps its prose at about 70 characters, and the narrow bubble
 * wrapped it again — each sentence broke twice, at the file's line end and at ours. Join the lines of each
 * paragraph into one flowing line so it wraps only where the screen does. Words are unchanged; blank lines
 * still separate paragraphs, and the banner's rows of dashes stay on their own lines.
 */
private fun reflowLicences(text: String): String {
    val blocks = mutableListOf<String>()
    val para = StringBuilder()
    fun flush() {
        if (para.isNotEmpty()) { blocks.add(para.toString()); para.setLength(0) }
    }
    for (raw in text.split("\n")) {
        val line = raw.trim()
        when {
            line.isEmpty() -> flush()
            line.all { it == '-' } -> { flush(); blocks.add(line) }
            else -> { if (para.isNotEmpty()) para.append(' '); para.append(line) }
        }
    }
    flush()
    return blocks.joinToString("\n\n")
}