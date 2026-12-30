package io.vogsphere.tetnic.wallet.ui.screens

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.vogsphere.collections.ImmutableBytes
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.SectionTitle
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.Crypto
import io.vogsphere.tetnic.wallet.wallet.KeyMaterial
import io.vogsphere.tetnic.wallet.wallet.KeyVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * On-device check of the wallet layer without developer mode: native MCL library,
 * crypto context with the bundled canonical generators, key pair, user signature, Keystore vault store + reload.
 * Each step reports PASS/FAIL with timing or the error, so a screenshot tells us exactly what works.
 */
@Composable
fun SelfTestCard() {
    val ctx = LocalContext.current
    val cfg = LocalConfiguration.current
    val lines = remember { mutableStateListOf<String>() }
    var running by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    GlowCard(Modifier.fillMaxWidth()) {
        Column {
            SectionTitle("Self-test (wallet layer)")
            Text("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) · " +
                 "${Build.SUPPORTED_ABIS.firstOrNull()} · screen ${cfg.screenWidthDp}×${cfg.screenHeightDp} dp",
                 color = Tet.Muted, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(8.dp))
            Button(enabled = !running, onClick = {
                running = true; lines.clear()
                scope.launch {
                    withContext(Dispatchers.Default) { run(ctx) { line -> scope.launch { lines += line } } }
                    running = false
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Tet.Green)) { Text(if (running) "Running…" else "Run self-test", color = Tet.Bg) }
            lines.forEach {
                Text(it, color = if (it.startsWith("PASS")) Tet.Up else if (it.startsWith("FAIL")) Tet.Down else Tet.Muted,
                     fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall,
                     modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

private fun run(context: Context, out: (String) -> Unit) {
    fun <T> step(name: String, f: () -> T): T? = try {
        val t = System.nanoTime(); val r = f()
        out("PASS $name (${(System.nanoTime() - t) / 1_000_000} ms)"); r
    } catch (e: Throwable) {
        out("FAIL $name: ${e.javaClass.simpleName}: ${e.message?.take(180)}"); null
    }
    step("generators bundled") {
        checkNotNull(Crypto::class.java.getResource("/curves/vogon-curve-BLS12_381.G1.generator")) { "G1 missing" }
        checkNotNull(Crypto::class.java.getResource("/curves/vogon-curve-BLS12_381.G2.generator")) { "G2 missing" }
    }
    val c = step("load libmcljava + crypto context") { Crypto.context } ?: return
    val kp = step("create BLS key pair") { KeyMaterial.create(c) } ?: return
    val msg = ImmutableBytes("tetnic self-test".toByteArray())
    val sig = step("signAsUser") { kp.signAsUser(msg).toString() } ?: return
    step("encode + decode key, same signature") {
        val back = KeyMaterial.decode(KeyMaterial.encode(kp, c), c)
        check(back.signAsUser(msg).toString() == sig) { "signature differs after round trip" }
    }
    step("Keystore vault: store + reload, same signature") {
        val alias = "tetnic-wallet-selftest"
        java.io.File(context.filesDir, "$alias.key.enc").delete()
        val v = KeyVault(context, alias)
        val k1 = v.loadOrCreate()
        val k2 = KeyVault(context, alias).loadOrCreate()
        check(k1.signAsUser(msg).toString() == k2.signAsUser(msg).toString()) { "reloaded key signs differently" }
    }
    out("done")
}
