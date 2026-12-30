package io.vogsphere.tetnic.wallet.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import org.json.JSONObject

/** Opens [url] in the phone's own browser; only pages of the web, never another kind of address. */
fun openBrowser(context: Context, url: String) {
    val at = Uri.parse(url.removePrefix("url://"))
    if (at.scheme != "https" && at.scheme != "http") return
    try { context.startActivity(Intent(Intent.ACTION_VIEW, at).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    catch (e: android.content.ActivityNotFoundException) { Toast.makeText(context, "This phone has no browser.", Toast.LENGTH_LONG).show() }
}

/**
 * Makes the links in [content] work: a memory opens with [onMemory], a page of the web in the browser. The text of a link can say
 * anything, so the real address is shown before the phone leaves the app.
 */
@Composable
fun WithLinks(onMemory: (String) -> Unit, titles: Map<String, String>? = null, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var leaving by remember { mutableStateOf<String?>(null) }
    CompositionLocalProvider(LocalLinks provides { url -> val m = Markdown.memoryOf(url); if (m != null) onMemory(m) else leaving = url.removePrefix("url://") }, LocalTitles provides titles, content = content)
    leaving?.let { url ->
        AlertDialog(onDismissRequest = { leaving = null }, containerColor = Tet.Card,
            title = { Text("Open in the browser?", color = Tet.Ink, style = Type.h) }, text = { Text(url, color = Tet.Muted, style = Type.mono) },
            confirmButton = { MainButton("Open", small = true) { leaving = null; openBrowser(context, url) } },
            dismissButton = { SoftButton("Stay here", small = true) { leaving = null } })
    }
}

/** Where a tetnic shows a memory as a page of the web. The access key is never part of it. */
fun memoryPage(base: String, id: String) = base.trimEnd('/') + "/memory#" + id

/**
 * The page of a memory as the tetnic itself draws it. The key is handed to that page once it has loaded, and only to the memory
 * page of this very tetnic; every other address goes to the browser, without the key.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MemoryWebPage(base: String, token: String, id: String, modifier: Modifier = Modifier) {
    val home = Uri.parse(base)
    fun ours(u: Uri?) = u != null && u.scheme == home.scheme && u.authority == home.authority && u.path?.trimEnd('/') == "/memory"
    AndroidView(modifier = modifier, factory = { context ->
        WebView(context).apply {
            setBackgroundColor(Tet.Bg.toArgb())
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (ours(request.url)) return false
                    openBrowser(context, request.url.toString()); return true
                }
                override fun onPageFinished(view: WebView, url: String) {
                    if (token.isNotBlank() && ours(Uri.parse(url))) view.evaluateJavascript("window.tetnicKey && tetnicKey(${JSONObject.quote(token)})", null)
                }
            }
            loadUrl(memoryPage(base, id))
        }
    }, onRelease = { it.stopLoading(); it.destroy() })
}
