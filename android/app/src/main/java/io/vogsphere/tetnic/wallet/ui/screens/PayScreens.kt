package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import io.vogsphere.tetnic.wallet.ui.components.FieldRow
import io.vogsphere.tetnic.wallet.ui.components.GroupEmblem
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.style.TextOverflow
import androidx.fragment.app.FragmentActivity
import io.vogsphere.tetnic.wallet.ui.PhoneUnlock
import io.vogsphere.tetnic.wallet.ui.UnlockDeclinedException
import io.vogsphere.tetnic.wallet.ui.UnlockNotSetupException
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.wallet.KeptBy
import io.vogsphere.tetnic.wallet.wallet.Purse
import io.vogsphere.tetnic.wallet.wallet.WalletClient
import io.vogsphere.tetnic.wallet.wallet.WalletSend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import io.vogsphere.tetnic.wallet.payment.PaymentAddress
import io.vogsphere.tetnic.wallet.payment.PaymentAddressError
import io.vogsphere.tetnic.wallet.payment.PaymentAddressParser
import io.vogsphere.tetnic.wallet.ui.components.Fmt
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import java.math.BigDecimal

/*
 * Sending currency to another wallet and receiving it. The pages are the same for a wallet whose key is on this phone and for one that a tetnic keeps; the picture of the
 * wallet says which it is, on every page. What signs a payment of a phone wallet comes in through [PhoneSigner].
 */

/** Asks for the finger and signs with the key on this phone: the bytes for `/api/wallet/submit`. */
interface PhoneSigner { suspend fun sign(from: Purse, to: String, minor: Long): ByteArray }

/** What was scanned, pasted or typed, read as an address with or without "tetnic:" before it, or a sentence that says what is wrong. */
fun readRecipient(text: String): Result<PaymentAddress> {
    val t = text.trim().replace(Regex("\\s+"), "")
    return try { Result.success(PaymentAddressParser.parse(if (t.startsWith("tetnic:")) t else "tetnic:$t")) }
    catch (e: PaymentAddressError) { Result.failure(Exception(when (e) {
        is PaymentAddressError.ChecksumMismatch -> "One letter of this address is wrong. Scan or copy it again."
        is PaymentAddressError.WrongLength -> "This is not a whole wallet address. Scan or copy it again."
        is PaymentAddressError.BadAmount -> "The amount in this code cannot be read."
        else -> "This is not the address of a tetnic wallet."
    })) }
}

/** "1,000" is a thousand to one reader and one to another, so it is no amount. "0,125" can be read in one way only. */
private val TWO_WAYS = Regex("[1-9]\\d{0,2}(,\\d{3})+")

/** An amount as a person writes it, in the smallest unit; null when it is none, nothing, can be read in two ways, or has more than 9 decimals. */
fun minorOf(text: String): Long? = text.trim().takeIf { !it.matches(TWO_WAYS) }?.replace(',', '.')?.takeIf { it.matches(Regex("\\d{1,10}(\\.\\d{0,9})?|\\.\\d{1,9}")) }
    ?.let { runCatching { BigDecimal(it).movePointRight(9).longValueExact() }.getOrNull() }?.takeIf { it > 0 }

/** The group stands in the first 32 bytes of an address: about 43 letters that are the same for all its wallets. */
const val GROUP_PARTS = 11

/** The address in groups of four. Bright is what people compare: where the wallet itself begins, behind the group, and the end. */
fun inFours(address: String): AnnotatedString = buildAnnotatedString {
    val a = address.removePrefix("b58:"); val n = a.chunked(4)
    n.forEachIndexed { i, part -> withStyle(SpanStyle(color = if (i == GROUP_PARTS || i == GROUP_PARTS + 1 || i >= n.size - 2) Tet.Ink else Tet.Muted)) { append(part) }; if (i < n.size - 1) append(" ") }
}

/** Whether two addresses are wallets of the same group: the group stands in their first 32 bytes. */
fun sameChain(a: String, b: String): Boolean = runCatching { WalletSend.decodeAddress(a).copyOf(32).contentEquals(WalletSend.decodeAddress(b).copyOf(32)) }.getOrDefault(false)

/**
 * The wallet that pays: the one that was picked, unless the money goes to another group. An administrator sees the wallets of other
 * people too; the app never takes one of those by itself.
 */
fun payerFor(all: List<Purse>, picked: String?, to: String?): Purse? {
    val p = all.firstOrNull { it.address == picked }
    if (p != null && (to == null || sameChain(p.address, to))) return p
    val own = all.filter { it.mine }
    return to?.let { t -> own.filter { it.address != t && sameChain(it.address, t) }.maxByOrNull { it.balance } } ?: p ?: own.firstOrNull()
}

private enum class Step { Form, Scan, Check, Done }

/** The wallet that pays or receives, on top of the pages. A tap goes to the next one when there are several. */
@Composable
internal fun ThisWallet(p: Purse, where: String, onNext: (() -> Unit)?) =
    QuietCard(Modifier.fillMaxWidth().widthIn(max = 560.dp).clip(RoundedCornerShape(22.dp)).then(if (onNext != null) Modifier.clickable(onClick = onNext) else Modifier)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            KeptMark(p.keptBy, 46.dp)
            Column(Modifier.weight(1f)) {
                Text(p.name, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(keptWords(p.keptBy, where), color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) { Text(Fmt.amount(p.amount, 4), color = Tet.Ink, style = Type.h); if (onNext != null) Text("change", color = Tet.Green, style = Type.small) }
        }
    }

/** [first] is the wallet it was opened for, [all] every wallet of this person, [start] an address that was scanned before. */
@Composable
fun SendScreen(first: String?, all: List<Purse>, entryOf: (Purse) -> TetnicEntry?, signer: PhoneSigner?, start: String? = null, onBlock: ((Purse, Long) -> Unit)? = null, onPaid: () -> Unit = {}, onBack: () -> Unit) {
    val context = LocalContext.current
    val go = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(Step.Form) }
    var to by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var payer by rememberSaveable { mutableStateOf(first) }
    var said by remember { mutableStateOf<String?>(null) }
    // One payment has one number. It stays while the same payment is tried again, so a lost answer can never make it pay twice.
    var id by rememberSaveable { mutableStateOf("") }
    var signed by remember { mutableStateOf<ByteArray?>(null) }
    // The payment nobody knows the end of. Whoever goes back and comes again with the same one keeps its number.
    var open by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var block by rememberSaveable { mutableStateOf<Long?>(null) }
    var left by rememberSaveable { mutableStateOf<Long?>(null) }
    fun take(text: String) {
        if (GiftLinks.take(text)) { step = Step.Form; return }
        readRecipient(text).fold({ a ->
            to = a.address.removePrefix("b58:"); said = null; step = Step.Form
            a.amount?.let { amount = BigDecimal(it).movePointLeft(9).stripTrailingZeros().toPlainString() }
            // A scanned wallet chooses the group: pay from a wallet there if this person has one.
            payer = payerFor(all, payer, to)?.address
        }, { said = it.message; step = Step.Form })
    }
    LaunchedEffect(start) { if (start != null && to.isBlank()) take(start) }
    BackHandler(enabled = step != Step.Form && !busy) { if (step == Step.Done) onBack() else step = Step.Form }
    val from = payerFor(all, payer, null)
    val entry = from?.let(entryOf)
    if (from == null || entry == null) { Page("Send", "", onBack) { Text("You need a wallet first.", color = Tet.Muted, style = Type.small) }; return }
    val where = entry.tokenLabel.ifBlank { "Tetnic" }
    val good = if (to.isBlank()) null else readRecipient(to)
    val minor = minorOf(amount)
    val trouble = when {
        good == null -> null
        good.isFailure -> good.exceptionOrNull()?.message
        to == from.address -> "This is the same wallet."
        !sameChain(from.address, to) -> "This wallet belongs to another group. Coins of $where stay in this group."
        else -> null
    }
    val tooMuch = minor != null && minor > from.balance
    when (step) {
        Step.Scan -> QrScanner(onScan = { take(it) })
        Step.Form -> Page("Send", where, onBack) {
            Text("From", color = Tet.Ink, style = Type.h)
            val others = all.filter { it.mine || it.address == from.address }
            if (!from.mine) Text("This is someone else's wallet. You can pay from it because you are an administrator.", color = Tet.Warn, style = Type.small)
            Column(Modifier.tour("from", says = from.name + ", " + Fmt.amount(WalletClient.coins(from.balance), 9) + " coins" + if (from.keptBy == KeptBy.Phone) ", kept on this phone" else ", kept by $where")) { ThisWallet(from, where, if (others.size > 1) ({ payer = others[(others.indexOfFirst { it.address == from.address } + 1) % others.size].address }) else null) }
            Text("To", color = Tet.Ink, style = Type.h, modifier = Modifier.padding(top = 6.dp))
            TetField(to, "Wallet address", Modifier.widthIn(max = 560.dp).tour("to", says = if (to.isBlank()) "no address yet" else "an address is in")) { val t = it.trim(); if (t.startsWith("tetnic:") && t.length > 70) take(t) else { to = t; said = null } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Paste", icon = TetIcons.Paste, small = true) {
                    val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                    val t = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (t.isBlank()) said = "Nothing was copied." else take(t)
                }
                all.filter { it.mine && it.address != from.address && sameChain(it.address, from.address) }.take(4).forEach { o -> SoftButton(o.name, small = true) { to = o.address; said = null } }
            }
            (said ?: trouble)?.let { Text(it, color = Tet.Down, style = Type.small) }
            if (good?.isSuccess == true && trouble == null) Pill(all.firstOrNull { it.mine && it.address == to }?.let { "Your wallet ${it.name}" } ?: "The address is complete", kind = PillKind.Ok)
            FieldRow("Amount", amount, "0.00", Modifier.padding(top = 6.dp).widthIn(max = 560.dp).tour("amount", says = if (amount.isBlank()) "no amount yet" else amount), number = true) { amount = it }
            if (amount.isNotBlank() && minor == null) Text("Write an amount like 1000 or 12.5", color = Tet.Down, style = Type.small)
            else if (tooMuch) Text(if (from.known) "There is not enough in this wallet." else "No tetnic of this group answers now, so nothing can be paid yet.", color = Tet.Down, style = Type.small)
            Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(top = 6.dp).tour("go", says = "Scan, Continue"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SoftButton("Scan", Modifier.weight(1f), icon = TetIcons.Scan) { step = Step.Scan }
            MainButton("Continue", Modifier.weight(1f), icon = TetIcons.Forward, enabled = good?.isSuccess == true && trouble == null && minor != null && !tooMuch) {
                if (open != "${from.address} $to $minor") { id = java.util.UUID.randomUUID().toString(); signed = null }
                said = null; step = Step.Check
            }
            }
        }
        Step.Check -> Page("Check and send", where, if (busy) null else ({ step = Step.Form })) {
            GlowCard(Modifier.fillMaxWidth().tour("check", says = "You send " + Fmt.amount(BigDecimal(minor ?: 0).movePointLeft(9), 9) + " coins of $where's group")) { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("You send", color = Tet.Muted, style = Type.small)
                Text(Fmt.amount(BigDecimal(minor ?: 0).movePointLeft(9), 9), color = Tet.Ink, style = Type.hero, maxLines = 1)
                Text("coins of $where's group", color = Tet.Muted, style = Type.small)
            } }
            ThisWallet(from, where, null)
            QuietCard(Modifier.fillMaxWidth().widthIn(max = 560.dp).tour("compare", says = "the address in fours; compare the bright letters")) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { IconChip(TetIcons.Person); Text(all.firstOrNull { it.address == to }?.let { "To your wallet ${it.name}" } ?: "To this wallet", color = Tet.Ink, style = Type.h) }
                Text(inFours(to), style = Type.mono, modifier = Modifier.padding(top = 12.dp))
                Text("Compare the bright letters with what you were given.", color = Tet.Muted, style = Type.small, modifier = Modifier.padding(top = 8.dp))
            }
            said?.let { Text(it, color = Tet.Down, style = Type.small) }
            Text(if (busy) "The group is deciding…" else "A payment cannot be taken back.", color = Tet.Muted, style = Type.small)
            if (from.keptBy == KeptBy.Phone && signer == null) Text("The keys on the phone are not switched on yet.", color = Tet.Warn, style = Type.small)
            MainButton(if (busy) "Sending…" else if (said != null) "Try again" else "Send", Modifier.widthIn(max = 560.dp).fillMaxWidth().tour("send", says = "A payment cannot be taken back."), icon = TetIcons.Finger, enabled = !busy && minor != null && (from.keptBy == KeptBy.Tetnic || signer != null)) {
                busy = true; said = null
                go.launch {
                    try {
                        val client = WalletClient(entry); val m = minor!!
                        val paid = if (from.keptBy == KeptBy.Phone) {
                            val bytes = signed ?: signer!!.sign(from, to, m).also { signed = it }
                            withContext(Dispatchers.IO) { client.submit(bytes) }
                        } else {
                            if (!PhoneUnlock.confirm(context as FragmentActivity, "Send ${Fmt.amount(BigDecimal(m).movePointLeft(9), 9)} coins", "From ${from.name}, kept by $where")) throw UnlockDeclinedException("Nothing was sent.")
                            withContext(Dispatchers.IO) { client.send(from.address, to, m, id) }
                        }
                        open = ""; block = paid.epoch; left = paid.balance ?: withContext(Dispatchers.IO) { runCatching { client.balance(from.address).first }.getOrNull() }; step = Step.Done; onPaid()
                    } catch (e: CancellationException) { throw e
                    } catch (e: WalletClient.Refused) { if (e.status == 422) signed = null; if (e.status != 409) open = if (e.status >= 500 && e.status != 503) "${from.address} $to $minor" else ""; said = e.message
                    } catch (e: UnlockDeclinedException) { said = "Nothing was sent."
                    } catch (e: UnlockNotSetupException) { said = e.message
                    } catch (e: Exception) { open = "${from.address} $to $minor"; said = "No answer came from $where. Try again: the same payment is never made twice." }
                    busy = false
                }
            }
        }
        Step.Done -> Page("Sent", where, null) {
            GlowCard(Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(TetIcons.Done, null, tint = Tet.Green, modifier = Modifier.size(76.dp))
                Text(Fmt.amount(BigDecimal(minor ?: 0).movePointLeft(9), 9), color = Tet.Ink, style = Type.hero, maxLines = 1)
                Text("to " + (all.firstOrNull { it.address == to }?.name ?: shortAddress(to)), color = Tet.Muted, style = Type.body)
                block?.let { Pill("In block $it", kind = PillKind.Ok) }
            } }
            left?.let { l -> ThisWallet(from.copy(balance = l), where, null) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MainButton("Done", onClick = onBack)
                block?.let { n -> onBlock?.let { f -> SoftButton("Look at the block") { f(from, n) } } }
            }
        }
    }
}

/** The address as a code. While it is open it watches the wallet and says at once when something arrives. */
@Composable
fun ReceiveScreen(p: Purse, entry: TetnicEntry, onBack: () -> Unit) {
    val context = LocalContext.current
    var amount by rememberSaveable { mutableStateOf("") }
    val before by rememberSaveable { mutableStateOf(p.balance) }
    val now = load(p.address, everyMs = 2000) { WalletClient(entry).balance(p.address).first }.value ?: p.balance
    Page("Receive", entry.tokenLabel, onBack) {
        val code = PaymentAddressParser.format("b58:" + p.address, minorOf(amount)?.let { java.math.BigInteger.valueOf(it) })
        val rest: @Composable (Modifier) -> Unit = { m -> Column(m.widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(inFours(p.address), style = Type.mono, textAlign = TextAlign.Center, modifier = Modifier.tour("address", says = "the address, in fours"))
            Text("Only coins of this group can come to this address.", color = Tet.Muted, style = Type.small, textAlign = TextAlign.Center)
            FieldRow("Ask for", amount, "any amount", Modifier.tour("ask", says = if (amount.isBlank()) "any amount" else amount), number = true) { amount = it }
            if (amount.isNotBlank() && minorOf(amount) == null) Text("Write an amount like 1000 or 12.5", color = Tet.Down, style = Type.small)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).tour("share", says = "Copy, Share"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SoftButton("Copy", Modifier.weight(1f), icon = TetIcons.Copy) { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("wallet address", code)) }
                MainButton("Share", Modifier.weight(1f), icon = TetIcons.Share) { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code), null)) }
            }
        } }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.tour("wallet", says = p.name + ", " + Fmt.amount(WalletClient.coins(now), 9) + " coins")) { ThisWallet(p.copy(balance = now), entry.tokenLabel, null) }
            if (now > before) GlowCard(Modifier.fillMaxWidth().widthIn(max = 560.dp).tour("arrived", says = "+" + Fmt.amount(WalletClient.coins(now - before), 9) + " arrived just now")) { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(TetIcons.Done, null, tint = Tet.Green, modifier = Modifier.size(44.dp))
                Column { Text("+" + Fmt.amount(WalletClient.coins(now - before), 9), color = Tet.Ink, style = Type.big, maxLines = 1); Text("arrived just now", color = Tet.Muted, style = Type.small) }
            } }
            // Unfolded: the code on the left, what belongs to it beside it, so that nothing has to be scrolled.
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                if (maxWidth >= 560.dp) Row(Modifier.widthIn(max = 760.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).tour("code", says = "the code to scan"), contentAlignment = Alignment.Center) { QrPicture(code, Modifier.widthIn(max = 320.dp).fillMaxWidth(), emblem = true) }
                    rest(Modifier.weight(1f))
                }
                else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) { QrPicture(code, Modifier.widthIn(max = 272.dp).fillMaxWidth().tour("code", says = "the code to scan"), emblem = true); rest(Modifier) }
            }
        }
    }
}

/**
 * A QR code, dark on white with its white border, as every scanner wants it. With [emblem] the sign of a group stands in the
 * middle: it hides about 4 of 100 squares, and the code is then written so that 25 of 100 may be missing.
 */
@Composable
fun QrPicture(text: String, modifier: Modifier = Modifier, emblem: Boolean = false) {
    val m = remember(text, emblem) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, buildMap<EncodeHintType, Any> { put(EncodeHintType.MARGIN, 3); if (emblem) put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.Q) }) }
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(Color.White), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "Code to scan" }) {
            val s = size.width / m.width
            for (y in 0 until m.height) for (x in 0 until m.width) if (m.get(x, y)) drawRect(Color.Black, Offset(x * s, y * s), Size(s + 0.5f, s + 0.5f))
        }
        if (emblem) Box(Modifier.fillMaxWidth(0.2f).aspectRatio(1f).background(Color.White, CircleShape).padding(3.dp)) { GroupEmblem(Modifier.fillMaxSize()) }
    }
}
