package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.data.TetnicsState
import io.vogsphere.tetnic.wallet.data.rootPrefix
import io.vogsphere.tetnic.wallet.ui.TetnicConnect
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.Bootstrap
import io.vogsphere.tetnic.wallet.wallet.LoginApproval
import io.vogsphere.tetnic.wallet.wallet.TokenGrant

/**
 * The one way to add a tetnic, used by the scan page, the list of tetnics and the first start.
 *
 * An administrator code is one scan: the page says what the code does, and after "Connect" the phone becomes an administrator
 * and fetches its own access key ([TetnicsState.connect]). A code to share ("pair", also on every tetnic's front page) makes the
 * person's own first key there ([TetnicsState.signUp]), or takes a key that the person types. [scanAtOnce]: open with the scanner. What has no place here is said through [onStatus].
 */
@Composable
fun AddTetnic(tetnicsState: TetnicsState, onStatus: (String?) -> Unit, scanAtOnce: Boolean = false, centered: Boolean = false, onPay: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    val state by tetnicsState.ui.collectAsState()
    var scanning by remember { mutableStateOf(scanAtOnce && state.handed == null) }
    var typing by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<Bootstrap.Qr?>(null) }
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var root by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var way by remember { mutableStateOf(Way.New) }
    var me by remember { mutableStateOf(state.myName) }
    // An admin code is for becoming an administrator: the right is on unless the person turns it off.
    var admin by remember { mutableStateOf(true) }

    fun read(text: String) {
        // A code with coins opens its own page, wherever it is scanned.
        if (GiftLinks.take(text)) { onStatus(null); scanning = false; return }
        // The address of a wallet is for paying, wherever it is scanned.
        if (onPay != null && text.trim().startsWith("tetnic:") && readRecipient(text).isSuccess) { onPay(text.trim()); return }
        // So is the code of a sign-in page for signing in.
        if (LoginApproval.parseQr(text.trim()) != null) { onStatus(null); scanning = false; tetnicsState.signIn(text.trim()); return }
        val qr = Bootstrap.parseQr(text)
        if (qr == null) onStatus("This is not the code of a tetnic.") else { onStatus(null); tetnicsState.connectSeen(); found = qr; scanning = false }
    }
    val pickPicture = GalleryQrScan(onQr = { read(it) }, onNoQr = { onStatus("There is no code in this picture.") })

    val clipboard = LocalClipboardManager.current
    fun paste() {
        val text = clipboard.getText()?.text?.trim()
        val code = text?.let { if (LoginApproval.parseQr(it) != null) it else io.vogsphere.tetnic.wallet.wallet.Gift.find(it) ?: Bootstrap.findCode(it) }
        if (code == null) { onStatus("There is no code of a tetnic in the clipboard."); scanning = false } else read(code)
    }
    LaunchedEffect(state.handed) {
        val code = state.handed ?: return@LaunchedEffect
        tetnicsState.hand(null)
        scanning = false
        if (code.isEmpty()) onStatus("There is no code of a tetnic in what was shared.") else read(code)
    }

    if (scanning) {
        Box(Modifier.fillMaxSize()) {
            QrScanner(onScan = { read(it) }, onPaste = { paste() })
            SoftButton("Back", Modifier.align(Alignment.TopStart).padding(top = 4.dp), icon = TetIcons.Back, small = true) { scanning = false }
        }
        return
    }

    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        val qr = found
        val run = state.connect
        when {
            run != null && (run.busy || qr == null) -> GlowCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (run.busy) "One moment" else if (run.failed) "Not connected" else "Connected", color = Tet.Ink, style = Type.h)
                Text(run.line, color = if (run.failed) Tet.Down else Tet.Muted, style = Type.small)
            } }
            qr != null && qr.kind == Bootstrap.QrKind.PAIR -> QuietCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Add ${TokenGrant.hostShortName(Bootstrap.singleAddress(qr))}", color = Tet.Ink, style = Type.h)
                    Text(when (way) {
                        Way.New -> "You get your own access key there. The app opens this tetnic from now on."
                        Way.Account -> "Sign in, and this phone gets its own access key."
                        Way.Key -> "Type the access key you were given."
                    }, color = Tet.Muted, style = Type.small)
                    Text("${Bootstrap.singleAddress(qr)}, group ${rootPrefix(qr.chain)}", color = Tet.Muted, style = Type.mono)
                    if (way == Way.New) TetField(me, "Your name") { me = it }
                    if (way == Way.Key) { TetField(name, "Name") { name = it }; KeyField(key) { key = it } }
                    else {
                        TetField(email, "Email") { email = it }
                        KeyField(password, if (way == Way.New) "Choose a password (8 or more)" else "Password") { password = it }
                    }
                    run?.let { Text(it.line, color = Tet.Down, style = Type.small) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (way != Way.New) SoftButton("I am new here", small = true) { way = Way.New; tetnicsState.connectSeen() }
                        if (way != Way.Account) SoftButton("I have an account", small = true) { way = Way.Account; tetnicsState.connectSeen() }
                        if (way != Way.Key) SoftButton("I have a key", small = true) { way = Way.Key; tetnicsState.connectSeen() }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (way != Way.Key) MainButton(if (way == Way.New) "Get my key" else "Sign in",
                            enabled = "@" in email && password.length >= 8 && (way == Way.Account || me.isNotBlank())) {
                            tetnicsState.signUp(qr, me, email, password, existing = way == Way.Account)
                        } else MainButton("Add", enabled = key.isNotBlank()) {
                            tetnicsState.add(Bootstrap.pairTetnicEntry(qr, key, name.ifBlank { TokenGrant.hostShortName(Bootstrap.singleAddress(qr)) }))
                            key = ""; name = ""; found = null
                        }
                        SoftButton("Cancel") { found = null; password = ""; tetnicsState.connectSeen() }
                    }
                }
            }
            qr != null -> GlowCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Connect to ${TokenGrant.hostShortName(Bootstrap.singleAddress(qr))}?", color = Tet.Ink, style = Type.head)
                    Text("This phone becomes an administrator there and gets its own access key. You confirm twice with your finger.", color = Tet.Muted, style = Type.small)
                    Text(Bootstrap.singleAddress(qr), color = Tet.Muted, style = Type.mono)
                    Text("Your name goes along with the key, so that the agents there know who is speaking.", color = Tet.Muted, style = Type.small)
                    TetField(me, "Your name") { me = it }
                    Row(Modifier.toggleable(admin, role = Role.Switch) { admin = it }, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Administrator rights", color = Tet.Ink, style = Type.h)
                            Text("Shows the Admin pages. Agents you talk to can then change things there in your name too.", color = Tet.Muted, style = Type.small)
                        }
                        TetSwitch(admin) { admin = it }
                    }
                    run?.let { Text(it.line, color = Tet.Down, style = Type.small) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MainButton(if (run?.failed == true) "Try again" else "Connect", icon = TetIcons.Finger) { tetnicsState.setMyName(me); tetnicsState.connect(TetnicConnect.findFragmentActivity(context), qr, admin) }
                        SoftButton("Cancel") { found = null; tetnicsState.connectSeen() }
                    }
                }
            }
            else -> Unit
        }
        if (qr == null && run?.busy != true) {
            MainButton("Scan a code", icon = TetIcons.Scan) { onStatus(null); scanning = true }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, if (centered) Alignment.CenterHorizontally else Alignment.Start), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Choose a picture", icon = TetIcons.Picture, small = true) { onStatus(null); pickPicture() }
                SoftButton("Paste a code", icon = TetIcons.Paste, small = true) { onStatus(null); paste() }
                if (!typing) SoftButton("Type an address", small = true) { typing = true }
            }
            if (typing) QuietCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TetField(url, "Address, e.g. https://host:port") { url = it }
                    TetField(name, "Name") { name = it }
                    KeyField(key) { key = it }
                    TetField(root, "Id of the group (64 characters)") { root = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MainButton("Save", enabled = url.isNotBlank() && root.isNotBlank()) {
                            tetnicsState.addTetnic(url.trim(), root.trim(), name.ifBlank { TokenGrant.hostShortName(url.trim()) }, key)
                            url = ""; name = ""; key = ""; root = ""; typing = false
                        }
                        SoftButton("Cancel") { typing = false }
                    }
                }
            }
        }
    }
    // How it ended is said once, on the page where it was started.
    DisposableEffect(Unit) { onDispose { if (tetnicsState.ui.value.connect?.busy != true) tetnicsState.connectSeen() } }
    // The code is used up once it is claimed; nothing to try again with it.
    LaunchedEffect(state.connect) { if (state.connect?.let { !it.busy && !it.failed } == true) { found = null; password = "" } }
}

/** How a person gets in at the tetnic of a code to share. */
private enum class Way { New, Account, Key }

/** The access key, hidden while it is typed; the keyboard is told not to learn it. */
@Composable
private fun KeyField(value: String, hint: String = "Access key", onChange: (String) -> Unit) {
    var shown by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        TetField(value, hint, Modifier.weight(1f), secret = !shown) { onChange(it) }
        SoftButton(if (shown) "Hide" else "Show", small = true) { shown = !shown }
    }
}
