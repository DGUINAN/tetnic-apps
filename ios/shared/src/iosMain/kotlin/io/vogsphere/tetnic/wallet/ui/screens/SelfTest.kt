package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.vogsphere.tetnic.wallet.keys.keysSelfTest
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The iPhone keys, checked on the phone (Prax, 2026-12-27). The wallet libraries that sign on Android are not
 * built for the iPhone, so the Android card's work is not here; what IS on the phone is the Secure Enclave:
 * the sign-in key and the seal behind the 24 words. This runs [keysSelfTest] — make a key of its own, read its
 * public key, sign, verify, seal, open, compare, forget — and shows Apple's own answers.
 *
 * It asks for Face ID / the code twice, by design: that is the rule the keys enforce. It uses its own key
 * alias and forgets it at the end, so a paired tetnic's key is never touched. The work is off the main thread,
 * because the prompt is shown while it runs.
 */
@Composable
fun SelfTestCard() {
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    QuietCard(Modifier.fillMaxWidth()) {
        Text(
            "The test makes a sign-in key of its own, signs, seals, opens and forgets it. Then it signs a payment of a known " +
                "test wallet and compares it with what Android makes; nothing is sent. It asks for Face ID, Touch ID or the " +
                "code more than once, and it never touches your keys or your wallets.",
            color = Tet.Muted, style = Type.small,
        )
        SoftButton(if (running) "Testing…" else "Test the keys on this phone", small = true, enabled = !running) {
            running = true; report = null
            scope.launch {
                val text = withContext(Dispatchers.Default) {
                    runCatching { keysSelfTest() }.fold({ it }, { "FAIL — ${it::class.simpleName}: ${it.message}" })
                }
                report = text; running = false
            }
        }
        report?.let { Text(it, color = Tet.Ink, style = Type.mono) }
    }
}
