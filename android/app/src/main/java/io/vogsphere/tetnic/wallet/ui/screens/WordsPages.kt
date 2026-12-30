package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import io.vogsphere.tetnic.wallet.BuildConfig
import io.vogsphere.tetnic.wallet.keys.PendingWallet
import io.vogsphere.tetnic.wallet.keys.RecoveryWords
import io.vogsphere.tetnic.wallet.ui.PhoneWallets
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.KeptBy
import io.vogsphere.tetnic.wallet.wallet.Purse
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import kotlinx.coroutines.launch

/*
 * The 24 words of the wallets on this phone: shown once to be written down, asked back, and typed in again on a new phone.
 * Nothing here is kept with rememberSaveable: the system would write the words to its disk.
 */

/** No pictures of this page, neither by the person nor by the list of open apps. A test build lets me look at it. */
@Composable
private fun NoPictures() {
    val window = (LocalContext.current as? Activity)?.window ?: return
    if (BuildConfig.DEBUG) return
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

@Composable
fun ShowWords(words: List<String>, onBack: () -> Unit, again: Boolean = false, onNext: () -> Unit) {
    NoPictures()
    Page("Your 24 words", if (again) "For all wallets on this phone" else "Write them down on paper", onBack) {
        KeptLine(KeptBy.Phone, "")
        Text("With these words you bring your wallets back when this phone is lost. Whoever has them can take the coins. Nobody else can give them to you again, not even we.",
            color = Tet.Muted, style = Type.small, modifier = Modifier.widthIn(max = 640.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().widthIn(max = 720.dp)) {
            // Down the columns, as people write lists.
            val columns = if (maxWidth >= 560.dp) 4 else if (maxWidth >= 380.dp) 3 else 2
            val rows = (words.size + columns - 1) / columns
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(columns) { c -> Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (r in 0 until rows) words.getOrNull(c * rows + r)?.let { w -> Word(c * rows + r + 1, w) }
                } }
            }
        }
        MainButton(if (again) "Done" else "I have written them down", icon = if (again) null else TetIcons.Forward, onClick = onNext)
    }
}

@Composable
private fun Word(n: Int, w: String) =
    Row(Modifier.fillMaxWidth().background(Tet.Card, RoundedCornerShape(12.dp)).border(1.dp, Tet.Line, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$n", color = Tet.Faint, style = Type.small, modifier = Modifier.width(24.dp)); Text(w, color = Tet.Ink, style = Type.body, maxLines = 1)
    }

/** Asks for three of the words, each out of six. A wrong one sends back to the paper, not into an error. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskWords(words: List<String>, onBack: () -> Unit, onRight: () -> Unit) {
    NoPictures()
    val random = remember { java.security.SecureRandom() }
    val asked = remember(words) { words.indices.shuffled(random).take(3).sorted() }
    val offers = remember(words) { asked.map { i -> (words.filterIndexed { j, w -> j != i && w != words[i] }.distinct().shuffled(random).take(5) + words[i]).shuffled(random) } }
    var at by remember { mutableStateOf(0) }
    var wrong by remember { mutableStateOf(false) }
    Page("Check your paper", "${at + 1} of ${asked.size}", onBack) {
        Text("Which is word number ${asked[at] + 1}?", color = Tet.Ink, style = Type.head)
        FlowRow(Modifier.widthIn(max = 560.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            offers[at].forEach { w -> SoftButton(w) { if (w == words[asked[at]]) { wrong = false; if (at == asked.size - 1) onRight() else at++ } else wrong = true } }
        }
        if (wrong) Text("That is another one of your words. Look at number ${asked[at] + 1} on your paper.", color = Tet.Down, style = Type.small)
    }
}

/** What is wrong with typed words, as a sentence, or null when they are a good set. */
fun wordsTrouble(typed: List<String>): String? {
    typed.forEachIndexed { i, w -> if (w !in RecoveryWords.WORDS) return "Word ${i + 1}, \"$w\", is not one of the words that are used. Look at its letters." }
    if (typed.size != 24) return "These are ${typed.size} words. There must be 24."
    return if (runCatching { RecoveryWords.decode(typed) }.isFailure) "These are good words, but not a set that belongs together. Look at their order." else null
}

fun wordsOf(text: String): List<String> = text.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }

/** Typing the words of another phone. The page does not say what was typed to any keyboard that learns. */
@Composable
fun TypeWords(onBack: () -> Unit, onWords: (List<String>) -> Unit) {
    NoPictures()
    var text by remember { mutableStateOf("") }
    var said by remember { mutableStateOf<String?>(null) }
    Page("Bring a wallet back", "From its 24 words", onBack) {
        KeptLine(KeptBy.Phone, "")
        Text("Type the 24 words in their order, with a space between them.", color = Tet.Muted, style = Type.small)
        TetField(text, "First word, second word, …", Modifier.widthIn(max = 720.dp), words = true) { text = it; said = null }
        val n = wordsOf(text).size
        Text("$n of 24", color = if (n == 24) Tet.Green else Tet.Muted, style = Type.small)
        said?.let { Text(it, color = Tet.Down, style = Type.small) }
        MainButton("Bring it back", enabled = n >= 24) { val w = wordsOf(text); val t = wordsTrouble(w); if (t == null) onWords(w) else said = t }
    }
}

// ---- how they follow each other ----------------------------------------------------------------------------------------

/** What went wrong with a key on this phone, for a person. */
internal fun trouble(e: Throwable): String = when (e) {
    is io.vogsphere.tetnic.wallet.ui.UnlockDeclinedException -> "Nothing was done without your finger or PIN."
    is io.vogsphere.tetnic.wallet.wallet.WalletClient.Refused, is io.vogsphere.tetnic.wallet.ui.UnlockNotSetupException,
    is io.vogsphere.tetnic.wallet.keys.WalletKeyInvalidatedException, is IllegalStateException -> e.message ?: "That did not work."
    is java.io.IOException -> "The wallet is on this phone. Its tetnic cannot be reached now, so it is shown later."
    // The name of the fault stands with it: without it nobody can find out later what it was (an iPad, 2026-12-28).
    else -> "That did not work on this phone (${e::class.simpleName}${e.message?.let { ": " + it.take(120) }.orEmpty()})."
}

/** A new wallet with its key on this phone, or one brought back. The words are shown only for the first; later ones belong to the same words. */
@Composable
fun NewOnPhone(phone: PhoneWallets, mine: List<TetnicEntry>, onBack: () -> Unit, onMade: (Purse) -> Unit) {
    val activity = LocalContext.current as? FragmentActivity ?: return
    val groups = remember(mine) { mine.filter { runCatching { io.vogsphere.tetnic.wallet.keys.chainIdOf(it.keychainRoot) }.isSuccess }.distinctBy { it.keychainRoot.lowercase() } }
    var at by remember { mutableStateOf(groups.firstOrNull()) }
    var name by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<PendingWallet?>(null) }
    var page by remember { mutableStateOf("name") }
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val go = rememberCoroutineScope()
    val e = at ?: return Page("New wallet", "On this phone", onBack) { Text("This phone knows no group yet.", color = Tet.Muted, style = Type.small) }
    fun run(work: suspend () -> Purse) { busy = true; said = null; go.launch {
        runCatching { work() }.fold(onMade) { if (it is kotlinx.coroutines.CancellationException) throw it; said = trouble(it); page = "name" }; busy = false } }
    fun seal() = pending?.let { p -> run { phone.finish(activity, e, p) } }

    val fresh = pending as? PendingWallet.Fresh
    if (page != "name") BackHandler { page = if (page == "ask") "words" else "name" }
    when {
        page == "words" && fresh != null -> ShowWords(fresh.words, { page = "name" }) { page = "ask" }
        page == "ask" && fresh != null && !busy -> AskWords(fresh.words, { page = "words" }) { seal() }
        page == "type" && !busy -> TypeWords({ page = "name" }) { w -> run { phone.bringBack(activity, e, w, name.ifBlank { "My wallet" }) } }
        else -> Page("New wallet", "On this phone", onBack) {
            KeptLine(KeptBy.Phone, "")
            TetField(name, "Its name, for example Daily", Modifier.widthIn(max = 420.dp)) { name = it.take(60); said = null }
            if (groups.size > 1) {
                Text("For the coins of", color = Tet.Muted, style = Type.small)
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    groups.forEach { g -> SoftButton((if (g.id == e.id) "✓ " else "") + g.tokenLabel, small = true) { at = g; pending = null } }
                }
            }
            said?.let { Text(it, color = Tet.Down, style = Type.small) }
            MainButton(if (busy) "One moment…" else "Continue", enabled = name.isNotBlank() && !busy) {
                // The same words again after a step back or a refused finger: they may be on paper already.
                val p = pending?.takeIf { it.name == name.trim() } ?: runCatching { phone.begin(e, name) }.getOrElse { said = trouble(it); return@MainButton }
                pending = p
                // A new wallet is made
                // in one step; the 24 words are not forced on the person here, they come from the wallet's own button
                // ("Recovery words", after the finger or PIN) whenever the person wants them.
                seal()
            }
            Text("Your 24 recovery words bring this wallet back on a new phone. Open the wallet and tap Recovery words to see and write them down.", color = Tet.Muted, style = Type.small)
            SoftButton("Bring one back from its 24 words", small = true) { if (!busy) { said = null; page = "type" } }
        }
    }
}

/** The words once more, after the finger. */
@Composable
fun WordsAgain(phone: PhoneWallets, of: Purse, onBack: () -> Unit) {
    val activity = LocalContext.current as? FragmentActivity ?: return
    var words by remember { mutableStateOf<List<String>?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(of.address) { runCatching { phone.words(activity, of) }.fold({ words = it }) { if (it is kotlinx.coroutines.CancellationException) throw it; said = trouble(it) } }
    val w = words
    if (w != null) ShowWords(w, onBack, again = true, onNext = onBack)
    else Page("Your 24 words", "For all wallets on this phone", onBack) { Text(said ?: "Asking for your finger or PIN…", color = if (said != null) Tet.Down else Tet.Muted, style = Type.small) }
}
