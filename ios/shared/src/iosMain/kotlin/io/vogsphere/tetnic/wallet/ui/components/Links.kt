@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.UIKitView
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import kotlinx.cinterop.*
import platform.CoreGraphics.*
import platform.darwin.NSObject
import platform.Foundation.*
import platform.WebKit.*

/**
 * Opens [url] in the phone's own browser; only pages of the web, never another kind of address.
 * The context is the same one the Android version uses; the iPhone opens the address through it too.
 */
fun openBrowser(context: Context, url: String) {
    val at = Uri.parse(url.removePrefix("url://"))
    if (at.scheme != "https" && at.scheme != "http") return
    context.startActivity(Intent(Intent.ACTION_VIEW, at).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * Makes the links in [content] work: a memory opens with [onMemory], a page of the web in the browser. The text of a link can say
 * anything, so the real address is shown before the phone leaves the app. Same as on Android.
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
 * The page of a memory as the tetnic itself draws it, in a WKWebView. The key is handed to that page once it has loaded,
 * and only to the memory page of this very tetnic; every other address goes to the browser, without the key.
 * The web view never loads a file; only pages are fetched.
 */
@Composable
fun MemoryWebPage(base: String, token: String, id: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val home = NSURLComponents(base)
    fun ours(u: NSURL?): Boolean {
        if (u == null) return false
        // Read scheme, host and port with NSURLComponents, not by cutting text: this decides
        // whether the access key is handed out, so our reading and WebKit's must be the same.
        val c = NSURLComponents(u.absoluteString ?: return false) ?: return false
        val port = c.port?.stringValue?.toIntOrNull() ?: -1
        val homePort = home.port?.stringValue?.toIntOrNull() ?: -1
        if (c.host.isNullOrEmpty() || home.host.isNullOrEmpty()) return false
        return c.scheme.equals(home.scheme, ignoreCase = true) &&
            c.host.equals(home.host, ignoreCase = true) &&
            port == homePort &&
            c.path?.trimEnd('/') == "/memory"
    }

    val delegate = remember(base, token, id) {
        object : NSObject(), WKNavigationDelegateProtocol {
            override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
                val url = decidePolicyForNavigationAction.request.URL
                when {
                    ours(url) -> decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
                    decidePolicyForNavigationAction.targetFrame?.mainFrame == false -> decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
                    else -> { url?.absoluteString?.let { openBrowser(context, it) }; decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel) }
                }
            }
            override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) {
                // Check the address the page actually loaded, at this moment, not one remembered earlier.
                if (token.isNotBlank() && ours(webView.URL)) {
                    webView.evaluateJavaScript("window.tetnicKey && tetnicKey(${jsonString(token)})", null)
                }
            }
        }
    }

    UIKitView(
        modifier = modifier,
        factory = {
            val configuration = WKWebViewConfiguration()
            configuration.preferences.javaScriptEnabled = true
            // Nothing of the page stays on the phone.
            configuration.websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore()
            WKWebView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = configuration).also { webView ->
                webView.navigationDelegate = delegate
                webView.backgroundColor = platform.UIKit.UIColor(
                    red = Tet.Bg.red.toDouble(), green = Tet.Bg.green.toDouble(),
                    blue = Tet.Bg.blue.toDouble(), alpha = Tet.Bg.alpha.toDouble(),
                )
                webView.loadRequest(platform.Foundation.NSURLRequest(platform.Foundation.NSURL(string = memoryPage(base, id))!!))
            }
        },
        onRelease = { it.stopLoading() },
    )
}

/** Quote [s] as a JSON string literal, as org.json does on Android. */
private fun jsonString(s: String): String = buildString {
    append('"')
    for (ch in s) when (ch) {
        '"' -> append("\\\"")
        '\\' -> append("\\\\")
        '\n' -> append("\\n")
        '\r' -> append("\\r")
        '\t' -> append("\\t")
        else -> if (ch.code < 0x20) append("\\u${ch.code.toString(16).padStart(4, '0')}") else append(ch)
    }
    append('"')
}
