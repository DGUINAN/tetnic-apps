package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import io.vogsphere.tetnic.wallet.ui.PhoneUnlock
import io.vogsphere.tetnic.wallet.ui.UnlockDeclinedException
import io.vogsphere.tetnic.wallet.ui.UnlockNotSetupException
import io.vogsphere.tetnic.wallet.ui.components.FieldRow
import io.vogsphere.tetnic.wallet.ui.components.Fmt
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.Waiting
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.LoadFrom
import io.vogsphere.tetnic.wallet.wallet.Purse
import io.vogsphere.tetnic.wallet.wallet.TetnicStore
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.WalletClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal

/*
 * Loading an access key from one's own wallet. The coins go to the tetnic's cash register and the key gets the same value. The pages and the
 * rules of the number of a load are those of a payment (PayScreens).
 */

/**
 * The load nobody knows the end of, after the tetnic said no with [status]. As for a payment: it stays [open] with its number
 * when the answer does not say what happened (5xx, but not 503 "not now"), it is as it was on 409, and it is over on a clear no.
 */
fun openAfterRefusal(status: Int, key: String, open: String): String = if (status == 409) open else if (status >= 500 && status != 503) key else ""

private enum class LoadStep { Form, Check, Done }

/** [entry] carries the key that is loaded; [keyName] is how the pages call it ("this access key", or its name). */
@Composable
/** [twoColumns]: the page has the whole width of a tablet; then what is asked stands on the left and what will happen beside it. */
fun LoadKeyScreen(entry: TetnicEntry, keyName: String, onLoaded: () -> Unit = {}, twoColumns: Boolean = false, onBack: () -> Unit) {
    val context = LocalContext.current
    val go = rememberCoroutineScope()
    val where = entry.tokenLabel.ifBlank { "Tetnic" }
    var step by rememberSaveable { mutableStateOf(LoadStep.Form) }
    var amount by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    // One load has one number. It stays while the same load is tried again, so a lost answer can never make it pay or load twice.
    var id by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf("") }
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var value by rememberSaveable { mutableStateOf<Long?>(null) }
    var fresh by rememberSaveable { mutableStateOf(true) }
    var block by rememberSaveable { mutableStateOf<Long?>(null) }
    var left by rememberSaveable { mutableStateOf<Long?>(null) }
    // This key's own wallets, and those of the other keys this phone holds for the same tetnic: the wallet's own key pays, and
    // the tetnic says which keys it may fill.
    val got = load(entry.id, entry.url) { WalletClient.loadSources(entry, TetnicStore(context).all()) { WalletClient(it).payable() } }
    var last by remember { mutableStateOf<List<LoadFrom>?>(null) }
    got.value?.let { last = it }
    val all = last
    val source = all?.firstOrNull { it.purse.address == picked } ?: all?.firstOrNull()
    val from = source?.purse
    val payerName = source?.payer?.tokenLabel?.ifBlank { "Tetnic" } ?: where
    val minor = minorOf(amount)
    val tooMuch = minor != null && from != null && minor > from.balance
    val coins = Fmt.amount(BigDecimal(minor ?: 0).movePointLeft(9), 9)
    // While the group decides, going back would lose sight of the load.
    BackHandler(enabled = step == LoadStep.Check || busy) { if (!busy) step = LoadStep.Form }

    when (step) {
        LoadStep.Form -> Page("Load", "Access key of $where", onBack) {
            val asked: @Composable () -> Unit = {
            Text("From", color = Tet.Ink, style = Type.h)
            if (all == null) Waiting(got, "your wallets")
            else if (from == null) QuietCard(Modifier.fillMaxWidth().widthIn(max = 560.dp)) {
                Text("No wallet kept by $where yet", color = Tet.Ink, style = Type.h)
                Text("Make one under Wallet: New wallet, kept by $where. Put coins in it, then load the key from it.", color = Tet.Muted, style = Type.small, modifier = Modifier.padding(top = 4.dp))
            }
            else {
                ThisWallet(from, payerName, if (all.size > 1) ({ picked = all[(all.indexOfFirst { it.purse.address == from.address } + 1) % all.size].purse.address }) else null)
                // Names repeat across keys: a wallet of another key says whose it is.
                if (source?.own == false) Text("A wallet of your key $payerName. That key pays.", color = Tet.Muted, style = Type.small)
            }
            if (from != null) {
                FieldRow("Amount", amount, "0.00", Modifier.padding(top = 6.dp).widthIn(max = 560.dp), number = true) { amount = it }
                if (amount.isNotBlank() && minor == null) Text("Write an amount like 1000 or 12.5", color = Tet.Down, style = Type.small)
                else if (tooMuch) Text("There is not enough in this wallet.", color = Tet.Down, style = Type.small)
                Text("The coins go to $where's cash register. The key can spend the same value here.", color = Tet.Muted, style = Type.small)
                MainButton("Continue", Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(top = 6.dp), icon = TetIcons.Forward, enabled = minor != null && !tooMuch) {
                    if (open != "${from.address} $minor") id = java.util.UUID.randomUUID().toString()
                    said = null; step = LoadStep.Check
                }
            }
        
            }
            if (twoColumns && from != null) Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { asked() }
                // Beside the form, what it will do, as it is being filled in.
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlowCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("You load", color = Tet.Muted, style = Type.small)
                        Text(coins, color = Tet.Ink, style = Type.hero, maxLines = 1)
                        Text("coins onto $keyName", color = Tet.Muted, style = Type.small)
                    } }
                    QuietCard(Modifier.fillMaxWidth()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { IconChip(TetIcons.Register); Text("To $where's cash register", color = Tet.Ink, style = Type.h) }
                    }
                }
            } else asked()
        }
        LoadStep.Check -> if (from == null) step = LoadStep.Form else Page("Check and load", where, if (busy) null else ({ step = LoadStep.Form })) {
            GlowCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("You load", color = Tet.Muted, style = Type.small)
                Text(coins, color = Tet.Ink, style = Type.hero, maxLines = 1)
                Text("coins onto $keyName", color = Tet.Muted, style = Type.small)
            } }
            ThisWallet(from, payerName, null)
            if (source?.own == false) Text("A wallet of your key $payerName. That key pays.", color = Tet.Muted, style = Type.small)
            QuietCard(Modifier.fillMaxWidth().widthIn(max = 560.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { IconChip(TetIcons.Register); Text("To $where's cash register", color = Tet.Ink, style = Type.h) }
                Text("Load $coins coins onto $keyName from ${from.name}. The coins go to $where's cash register.", color = Tet.Muted, style = Type.small, modifier = Modifier.padding(top = 10.dp))
            }
            said?.let { Text(it, color = Tet.Down, style = Type.small) }
            Text(if (busy) "The group is deciding…" else "A load cannot be taken back.", color = Tet.Muted, style = Type.small)
            MainButton(if (busy) "Loading…" else if (said != null) "Try again" else "Load", Modifier.widthIn(max = 560.dp).fillMaxWidth(), icon = TetIcons.Finger, enabled = !busy && minor != null && !tooMuch) {
                busy = true; said = null
                val m = minor!!; val key = "${from.address} $m"
                go.launch {
                    try {
                        if (!PhoneUnlock.confirm(context as FragmentActivity, "Load $coins coins", "Onto $keyName, from ${from.name}")) throw UnlockDeclinedException("Nothing was loaded.")
                        val src = source!!
                        val done = withContext(Dispatchers.IO) { WalletClient(src.payer).load(from.address, m, id, if (src.own) null else WalletClient.keyHash(entry.token)) }
                        open = ""; value = done.value; fresh = done.fresh; block = done.paid.epoch; left = done.paid.balance; step = LoadStep.Done; onLoaded()
                    } catch (e: CancellationException) { throw e
                    } catch (e: WalletClient.Refused) { open = openAfterRefusal(e.status, key, open); said = e.message
                    } catch (e: UnlockDeclinedException) { said = "Nothing was loaded."
                    } catch (e: UnlockNotSetupException) { said = e.message
                    } catch (e: Exception) { open = key; said = "No answer came from $where. Try again: the same load is never made twice." }
                    busy = false
                }
            }
        }
        LoadStep.Done -> Page("Loaded", where, null) {
            GlowCard(Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(TetIcons.Done, null, tint = Tet.Green, modifier = Modifier.size(76.dp))
                Text(Fmt.amount(WalletClient.coins(value ?: 0), 9), color = Tet.Ink, style = Type.hero, maxLines = 1)
                Text("coins on $keyName now", color = Tet.Muted, style = Type.body)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (fresh) Pill("+$coins", kind = PillKind.Ok) else Pill("This was loaded already", kind = PillKind.Quiet)
                    block?.let { Pill("In block $it", kind = PillKind.Ok) }
                }
            } }
            val l = left
            if (from != null && l != null) ThisWallet(from.copy(balance = l), payerName, null)
            MainButton("Done", onClick = onBack)
        }
    }
}
