package io.vogsphere.tetnic.wallet

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsetsController
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import io.vogsphere.tetnic.wallet.BuildConfig
import io.vogsphere.tetnic.wallet.data.AppState
import io.vogsphere.tetnic.wallet.data.TetnicsState
import io.vogsphere.tetnic.wallet.test.RemoteControl
import io.vogsphere.tetnic.wallet.ui.AppShell
import io.vogsphere.tetnic.wallet.ui.Dest
import io.vogsphere.tetnic.wallet.ui.screens.decodeGalleryQr
import io.vogsphere.tetnic.wallet.ui.theme.TetTheme
import io.vogsphere.tetnic.wallet.wallet.Bootstrap
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

// FragmentActivity (not ComponentActivity): BiometricPrompt — the login-key unlock (M-2 fix,
// 2026-12-16) — needs a FragmentActivity to host the prompt. FragmentActivity extends ComponentActivity,
// so everything else here is unchanged.
class MainActivity : FragmentActivity() {
    private var remoteControl: RemoteControl? = null
    private var appState: AppState? = null
    private var currentScreen: Dest = Dest.Home

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // M-33 (Claude, 2026-12-16, correction B): dark on dark — light system-bar icons, so they are
        // visible on the near-black background instead of disappearing into it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.setSystemBarsAppearance(
                0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = window.decorView.systemUiVisibility and
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        }

        // TEST-ONLY: remote-control channel, debug flavor only, never in release builds
        if (BuildConfig.DEBUG && BuildConfig.FLAVOR == "e2e") {
            appState = AppState(application)
            remoteControl = RemoteControl(
                context = this,
                port = 8765,
                onCommand = { cmd -> handleRemoteCommand(cmd) },
            )
            remoteControl?.start()
        }

        if (savedInstanceState == null) takeHanded(intent)

        setContent {
            TetTheme {
                if (BuildConfig.DEBUG && BuildConfig.FLAVOR == "e2e") {
                    AppShell(
                        state = appState!!,
                        onScreenChange = { dest -> currentScreen = dest },
                    )
                } else {
                    AppShell()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); takeHanded(intent) }

    /** A code shared from another app, as a picture, as text or as a link. It only opens the question "Connect to …?". */
    private fun takeHanded(intent: Intent?) {
        val tetnics = ViewModelProvider(this)[TetnicsState::class.java]
        when (intent?.action) {
            // An invite to a chat between people goes to the Chat tab's "Join", not to "Connect to …?".
            Intent.ACTION_VIEW -> if (!io.vogsphere.tetnic.wallet.ui.screens.GiftLinks.take(intent.dataString) && !io.vogsphere.tetnic.wallet.ui.screens.PeopleLinks.take(intent.dataString)) tetnics.hand(Bootstrap.findCode(intent.dataString ?: "") ?: "")
            Intent.ACTION_SEND -> {
                val picture = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (picture == null && (io.vogsphere.tetnic.wallet.ui.screens.GiftLinks.take(intent.getStringExtra(Intent.EXTRA_TEXT)) || io.vogsphere.tetnic.wallet.ui.screens.PeopleLinks.take(intent.getStringExtra(Intent.EXTRA_TEXT)))) return
                if (picture == null) tetnics.hand(Bootstrap.findCode(intent.getStringExtra(Intent.EXTRA_TEXT) ?: "") ?: "")
                else lifecycleScope.launch { val found = runCatching { decodeGalleryQr(this@MainActivity, picture) }.getOrNull() ?: ""; if (!io.vogsphere.tetnic.wallet.ui.screens.GiftLinks.take(found)) tetnics.hand(found) }
            }
        }
    }

    override fun onDestroy() {
        remoteControl?.stop()
        super.onDestroy()
    }

    private fun handleRemoteCommand(cmd: JSONObject): JSONObject {
        val action = cmd.optString("cmd", "")
        return when (action) {
            "status", "screen" -> JSONObject().put("ok", true)
                .put("screen", currentScreen.name.lowercase())
                .put("loading", appState?.ui?.value?.loading ?: false)
            "balances" -> {
                val balances = appState?.ui?.value?.balances ?: emptyList()
                val arr = JSONArray()
                for (b in balances) {
                    arr.put(JSONObject()
                        .put("asset", b.asset)
                        .put("total", b.total.toPlainString())
                        .put("available", b.available.toPlainString())
                        .put("held", b.held.toPlainString())
                        .put("venue", b.venue.baseUrl))
                }
                JSONObject().put("ok", true).put("balances", arr)
            }
            "wallets" -> {
                // Wallet layer not yet implemented — return empty list
                JSONObject().put("ok", true).put("wallets", JSONArray())
            }
            "select" -> JSONObject().put("ok", true).put("selected", cmd.optString("wallet", ""))
            "send" -> JSONObject().put("ok", false).put("error", "wallet layer not yet implemented")
            "receive" -> JSONObject().put("ok", false).put("error", "wallet layer not yet implemented")
            "trade" -> JSONObject().put("ok", false).put("error", "wallet layer not yet implemented")
            else -> JSONObject().put("ok", false).put("error", "unknown command: $action")
        }
    }
}
