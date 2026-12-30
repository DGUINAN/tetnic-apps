package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.PhoneUnlock
import io.vogsphere.tetnic.wallet.ui.components.GroupEmblem
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.RowsCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.LoginApproval
import io.vogsphere.tetnic.wallet.wallet.LoginKey
import io.vogsphere.tetnic.wallet.wallet.SHARED_LOGIN_KEY
import io.vogsphere.tetnic.wallet.wallet.PhoneTokenStore
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Admin login approval screen (plan §3, 2026-12-06).
 * The phone signs a LOGIN approval ONLY when it came from a QR the operator scanned on the screen
 * (approval id + nonce from the tetnic-approve:v1 QR). Never offer approve for a login that merely
 * appears in a pending list; strangers on the funnel can create those.
 * Shows the browser IP + user agent from the approval details.
 */
@Composable
fun LoginApproveScreen(
    context: Context,
    onClose: () -> Unit,
    // A tetnic's own code (admin code, connection code) scanned here belongs to "Connect a tetnic": hand it there
    // instead of refusing it.
    onConnectCode: (String) -> Unit = {},
    // The code of this sign-in page, when it was scanned somewhere else in the app.
    start: String? = null,
) {
    var qrUri by remember { mutableStateOf(start ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // The decision the tetnic took from this phone: the page says so, and offers no second answer.
    var answered by remember { mutableStateOf<String?>(null) }
    var scanned by remember { mutableStateOf(start != null) }
    var asked by remember { mutableStateOf<JSONObject?>(null) }
    val scope = rememberCoroutineScope()

    if (!scanned) {
        QrScanner(onScan = { uri ->
            val connect = io.vogsphere.tetnic.wallet.wallet.Bootstrap.findCode(uri)
            if (connect != null) onConnectCode(connect)
            else { qrUri = uri; error = null; asked = null; answered = null; scanned = true }
        }, modifier = Modifier.fillMaxSize())
        return
    }

    LaunchedEffect(qrUri) {
        busy = true
        try {
            val qr = LoginApproval.parseQr(qrUri) ?: throw IllegalArgumentException("This is not the code of a sign-in page.")
            // Build 212: the admin bootstrap answer carries a phone_token, stored encrypted per tetnic address. The approvals
            // GET wants it as Bearer (PhoneRoutes: "a paired phone token is required"). Never ask without one, never show it.
            val passes = PhoneTokenStore(context)
            val base = withContext(Dispatchers.IO) { LoginApproval.addressOf(qr.baseUrl) { passes.get(it) != null } }
            val phoneToken = base?.let { withContext(Dispatchers.IO) { passes.get(it) } }
                ?: throw IllegalStateException(
                    // The phone IS paired with that tetnic, the app just
                    // keys its stored token by the literal address, so a funnel name and a tailscale address are
                    // two different members to it. Say what is true and what to do (Claude, 2026-12-23).
                    "This phone knows this tetnic under another address. Scan its connection code once for this address."
                )
            asked = withContext(Dispatchers.IO) { fetchJson("$base/auth/approvals/${qr.approvalId}", phoneToken) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = plain(e) }
        finally { busy = false }
    }

    fun answer(json: JSONObject, decision: String) = scope.launch {
        busy = true; error = null
        try {
            val qr = LoginApproval.parseQr(qrUri) ?: throw IllegalArgumentException("This is not the code of a sign-in page.")
            // The wire form is CLOSED (review point C, Claude 2026-12-16): details_json is signed exactly as the GET served it;
            // purpose/expires come from the top level; the signed text has no trailing newline.
            val activity = io.vogsphere.tetnic.wallet.ui.TetnicConnect.findFragmentActivity(context)
                ?: throw IllegalStateException("The unlock prompt needs the app window. Restart the app and try again.")
            // The key of the tetnic this phone is about to answer: an answer meant for one is worth nothing at another.
            val base = withContext(Dispatchers.IO) { LoginApproval.addressOf(qr.baseUrl) { PhoneTokenStore(context).get(it) != null } }
                ?: throw IllegalStateException("This phone is not connected with this tetnic.")
            val loginKey = LoginKey(context, withContext(Dispatchers.IO) { PhoneTokenStore(context).loginKey(base) } ?: SHARED_LOGIN_KEY)
            val canonical = LoginApproval.canonicalBytes(
                json.optString("tetnic_id", ""), qr.approvalId, qr.nonce, json.optString("purpose", "login"),
                json.optString("details_json", ""), decision, json.optLong("expires", 0L),
            )
            // Unlock first (fingerprint or device credential), then sign; prompt on the UI thread, Keystore sign on IO.
            val sig = PhoneUnlock.signWithUnlock(activity, loginKey, canonical.toByteArray(Charsets.UTF_8))
            val (code, refused) = withContext(Dispatchers.IO) {
                // phone_id = first 16 hex of sha256 over the SPKI key, no prefix: the server's PhoneApprovals.phoneIdOf.
                val spkiDer = android.util.Base64.decode(loginKey.publicKeySpkiB64(), android.util.Base64.DEFAULT)
                val phoneId = io.vogsphere.tetnic.wallet.wallet.Bootstrap.sha256Hex(spkiDer).take(16)
                val body = LoginApproval.answerRequest(phoneId, decision, "ES256", sig, qr.nonce)
                val conn = URL("$base/auth/approvals/${qr.approvalId}/answer").openConnection() as HttpURLConnection
                conn.connectTimeout = 10_000
                conn.readTimeout = 10_000
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
                val c = conn.responseCode
                c to if (c in 200..299) null else runCatching {
                    conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }?.let { raw -> runCatching { JSONObject(raw).optString("error", raw) }.getOrDefault(raw) }
                }.getOrNull()
            }
            // Only 2xx is an answer that counts. Anything else: say what the tetnic said and stay here.
            if (code in 200..299) answered = decision else error = "The tetnic refused: ${refused ?: code}"
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = plain(e) }
        finally { busy = false }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val room = Modifier.widthIn(max = 480.dp).fillMaxWidth()
        GroupEmblem(Modifier.size(74.dp))
        answered?.let { a ->
            Text(if (a == "approved") "Signed in" else "Refused", color = Tet.Ink, style = Type.big)
            Text(if (a == "approved") "The page on your computer opens by itself." else "Nobody was signed in. If you did not expect this question, tell the administrator of your group.",
                color = Tet.Muted, style = Type.small, textAlign = TextAlign.Center)
            MainButton("Done", room) { onClose() }
            return@Column
        }
        Text(if (asked == null && error != null) "No sign-in" else "Sign in to the portal?", color = Tet.Ink, style = Type.big, textAlign = TextAlign.Center)
        val json = asked
        if (json == null) Text(error ?: "Asking the tetnic…", color = if (error != null) Tet.Down else Tet.Muted, style = Type.small, textAlign = TextAlign.Center)
        else {
            // details_json is text that is signed as it came; it is read here only to be shown.
            val d = runCatching { JSONObject(json.optString("details_json", "")) }.getOrNull() ?: JSONObject()
            val until = json.optLong("expires", 0L)
            Text("Did you just open this page of this tetnic yourself?", color = Tet.Muted, style = Type.small)
            RowsCard(listOf(
                "Tetnic" to (LoginApproval.parseQr(qrUri)?.baseUrl?.substringAfter("://")?.trimEnd('/') ?: "unknown"),
                "Page" to d.optString("surface", "").ifBlank { json.optString("purpose", "login") },
                "Browser" to d.optString("browser", "").ifBlank { "unknown" },
                "Asked from" to d.optString("ip", "").ifBlank { "unknown" },
                "Open until" to if (until > 0) java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(until)) else "unknown",
            ), room.tour("who", says = "tetnic, page, browser, asked from and open until")) { (what, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(what, color = Tet.Muted, style = Type.small)
                    Text(value, color = Tet.Ink, style = Type.small, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                }
            }
            Text("Signs with the key this phone keeps for this tetnic. It cannot move money.", color = Tet.Muted, style = Type.small, textAlign = TextAlign.Center, modifier = Modifier.tour("key", says = "the sign-in key of this phone; it cannot move money"))
            error?.let { Text(it, color = Tet.Down, style = Type.small, textAlign = TextAlign.Center) }
            MainButton(if (busy) "One moment…" else "Approve with fingerprint", room.tour("approve", says = if (busy) "one moment" else "your fingerprint signs the answer"), icon = TetIcons.Finger, enabled = !busy) { answer(json, "approved") }
            SoftButton("This is not me", room.tour("deny", says = "refuse it; nobody is signed in"), color = Tet.Down, enabled = !busy) { answer(json, "denied") }
        }
        if (!busy) SoftButton("Scan another code", Modifier.tour("again", says = "scan a different code"), small = true) { scanned = false }
    }
}

/** A sentence for a person; the texts thrown here are already that, the rest comes from the network. */
private fun plain(e: Exception): String = when (e) {
    is IllegalArgumentException, is IllegalStateException -> e.message ?: "It did not work."
    is java.io.IOException -> "This tetnic cannot be reached. Is the phone online?"
    else -> e.message ?: "It did not work."
}

/**
 * GET the approval view with the phone's token as Bearer. Build 212 answers a claimed admin QR with a
 * phone_token (the tetnic); the app stores it encrypted per tetnic address
 * ([PhoneTokenStore]) and this screen sends it here — PhoneRoutes answers "a paired phone token is
 * required" without one. The token is never shown. A refusal's error text is shown plainly instead of
 * as a stack trace.
 */
private fun fetchJson(url: String, phoneToken: String): JSONObject {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 10_000
    conn.readTimeout = 10_000
    conn.setRequestProperty("Authorization", "Bearer $phoneToken")
    val code = conn.responseCode
    val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)
        ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
    if (code !in 200..299) {
        val err = runCatching { JSONObject(raw).optString("error", raw) }.getOrDefault(raw)
        throw IllegalStateException("$code: ${err.ifEmpty { "the server refused the request" }}")
    }
    return JSONObject(raw)
}
