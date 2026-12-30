package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.components.FieldRow
import io.vogsphere.tetnic.wallet.ui.components.Fmt
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.PlanCard
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.Tiles
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.Waiting
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.plainError
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.KeyRow
import io.vogsphere.tetnic.wallet.wallet.WalletClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** For an administrator, on the page of one access key: put coins on it, give it a plan or take one away, and write a new plan. */
@Composable
internal fun CoinsAndPlans(ask: AdminClient, key: KeyRow, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var turn by remember { mutableStateOf(0) }
    var amount by rememberSaveable(key.hash) { mutableStateOf("") }
    var sure by remember { mutableStateOf(false) }
    var writing by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    val plans = load(turn) { ask.plans() }
    val has = load(key.hash, turn) { ask.plansOf(key.hash) }

    fun go(what: () -> Unit, after: () -> Unit = {}) { if (busy) return; busy = true; said = null; scope.launch {
        try { withContext(Dispatchers.IO) { what() }; after() } catch (e: CancellationException) { throw e } catch (e: Exception) { said = plainError(e) } finally { busy = false }
        turn++; onChanged()
    } }

    val minor = minorOf(amount)
    Row(Modifier.fillMaxWidth().widthIn(max = 560.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        FieldRow("Coins", amount, "100", Modifier.weight(1f), number = true) { amount = it }
        SoftButton("Load", icon = TetIcons.Coins, enabled = minor != null && !busy) { sure = true }
    }
    said?.let { Text(it, color = Tet.Down, style = Type.small) }

    Text("Plans", color = Tet.Ink, style = Type.h, modifier = Modifier.padding(top = 4.dp))
    if (plans.value == null || has.value == null) Waiting(if (plans.value == null) plans else has, "the plans")
    else Tiles(plans.value!!.sortedBy { it.id !in has.value!! }.map { p -> { mod: Modifier ->
        val given = p.id in has.value!!
        PlanCard(p, if (given) "on this key" else null, mod) {
            if (given) SoftButton("Take away", small = true, enabled = !busy) { go({ ask.takePlan(key.hash, p.id) }) }
            else SoftButton("Give to this key", small = true, enabled = !busy) { go({ ask.givePlan(key.hash, p.id) }) }
        }
    } }, least = 230, most = 2)
    if (!writing) SoftButton("Write a new plan", icon = TetIcons.Plus, small = true) { writing = true }
    else NewPlan(busy, { writing = false }) { name, read, written, daily ->
        go({ ask.savePlan(AdminClient.newPlan(name, read, written, daily, ask.plans().map { it.id }.toSet())) }) { writing = false }
    }

    if (sure && minor != null) AlertDialog(onDismissRequest = { sure = false }, containerColor = Tet.CardHi,
        title = { Text("Load ${Fmt.amount(WalletClient.coins(minor), 9)} coins onto “${key.label}”?", color = Tet.Ink, style = Type.h) },
        text = { Text("They can be used for models here. What is on a key cannot be taken off again.", color = Tet.Muted, style = Type.small) },
        confirmButton = { SoftButton("Load them", small = true) { sure = false; go({ ask.loadCoins(key.hash, minor) }) { amount = "" } } },
        dismissButton = { SoftButton("No", small = true) { sure = false } })
}

/** The few numbers that make a plan. Everything else of a plan is written in the portal. */
@Composable
private fun NewPlan(busy: Boolean, onNo: () -> Unit, onYes: (String, String, String, Long) -> Unit) = QuietCard(Modifier.fillMaxWidth().widthIn(max = 560.dp)) {
    var name by rememberSaveable { mutableStateOf("") }
    var read by rememberSaveable { mutableStateOf("1") }
    var written by rememberSaveable { mutableStateOf("4") }
    var daily by rememberSaveable { mutableStateOf("") }
    fun price(s: String) = s.trim().replace(',', '.').takeIf { minorOf(it) != null }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("A new plan", color = Tet.Ink, style = Type.h)
        TetField(name, "Its name") { name = it.take(60) }
        Text("Prices in coins of this group, for a million tokens", color = Tet.Muted, style = Type.small)
        FieldRow("Read", read, "1", number = true) { read = it }
        FieldRow("Written", written, "4", number = true) { written = it }
        FieldRow("Free tokens a day", daily, "none", number = true) { daily = it.filter(Char::isDigit).take(12) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("Cancel", Modifier.weight(1f)) { onNo() }
            MainButton("Save", Modifier.weight(1f), enabled = !busy && name.isNotBlank() && price(read) != null && price(written) != null) { onYes(name, price(read)!!, price(written)!!, daily.toLongOrNull() ?: 0) }
        }
    }
}
