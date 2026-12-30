package io.vogsphere.tetnic.wallet.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import io.vogsphere.tetnic.wallet.ui.PhoneUnlock
import io.vogsphere.tetnic.wallet.ui.PhoneWallets
import io.vogsphere.tetnic.wallet.ui.UnlockDeclinedException
import io.vogsphere.tetnic.wallet.ui.UnlockNotSetupException
import io.vogsphere.tetnic.wallet.ui.components.FieldRow
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.Pill
import io.vogsphere.tetnic.wallet.ui.components.PillKind
import io.vogsphere.tetnic.wallet.ui.components.Segments
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetField
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.KeptBy
import io.vogsphere.tetnic.wallet.wallet.PeopleChat
import io.vogsphere.tetnic.wallet.wallet.PeopleClient
import io.vogsphere.tetnic.wallet.wallet.Purse
import io.vogsphere.tetnic.wallet.wallet.Room
import io.vogsphere.tetnic.wallet.wallet.RoomMessage
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.TetnicStore
import io.vogsphere.tetnic.wallet.wallet.WalletClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The Chat tab's "People": rooms where two people on the same tetnic talk and send each other coins
//.
// A room is joined with an invite; nobody is found by name. What a payment bubble says is the tetnic's, from the real payment.

/** An invite that came from outside the app as a tetnic:chat/ link. The People page takes it into "Join" and empties it. */
object PeopleLinks {
    var invite by mutableStateOf("")
    /** Takes the link if it is a chat invite. @return whether it was one */
    fun take(text: String?): Boolean = text.orEmpty().takeIf { "tetnic:chat/" in it }?.let(PeopleChat::inviteOf)?.also { invite = it } != null
}

/** The Chat tab: the chats with models, and beside them the rooms with people. */
@Composable
fun ChatTab(wide: Boolean, onMemory: (String) -> Unit, onScan: () -> Unit) {
    var people by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(PeopleLinks.invite) { if (PeopleLinks.invite.isNotBlank()) people = true }
    Column(Modifier.fillMaxSize()) {
        Segments(listOf("Models", "People"), if (people) 1 else 0, Modifier.align(Alignment.CenterHorizontally).widthIn(max = 320.dp).fillMaxWidth().padding(bottom = 8.dp).tour("tabs", says = if (people) "People is chosen" else "Models is chosen")) { people = it == 1 }
        Box(Modifier.weight(1f).fillMaxWidth()) { if (people) PeopleScreen(wide) else ChatScreen(wide = wide, onMemory = onMemory, onScan = onScan) }
    }
}

private data class RoomAt(val key: TetnicEntry, val room: Room)
private enum class Start { None, New, Join, Scan }
private val CARD = RoundedCornerShape(18.dp)

@Composable
fun PeopleScreen(wide: Boolean, tetnicsState: io.vogsphere.tetnic.wallet.data.TetnicsState = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val tetUi by tetnicsState.ui.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keys = remember { TetnicStore(context).all().filter { it.token.isNotBlank() } }
    var rooms by remember { mutableStateOf<List<RoomAt>?>(null) }
    var mayStart by remember { mutableStateOf(emptyMap<String, Boolean>()) }
    var trouble by remember { mutableStateOf("") }
    var again by remember { mutableStateOf(0) }
    var open by rememberSaveable { mutableStateOf("") }             // "<key id>|<room>"
    var start by remember { mutableStateOf(Start.None) }
    var keyId by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var pasted by remember { mutableStateOf("") }
    var said by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val life = LocalLifecycleOwner.current
    // Only while the app is on the screen: in the background nothing is asked.
    LaunchedEffect(again) {
        life.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val asked = withContext(Dispatchers.IO) { keys.map { k -> runCatching { PeopleClient(k).roomsAndMay().let { (rs, may) -> Triple(k, rs.map { RoomAt(k, it) }, may) } } } }
                val got = asked.map { r -> r.map { it.second } }
                mayStart = asked.mapNotNull { r -> r.getOrNull()?.let { (k, _, may) -> may?.let { k.id to it } } }.toMap()
                if (got.any { it.isSuccess } || keys.isEmpty()) { rooms = got.flatMap { it.getOrDefault(emptyList()) }; trouble = "" }
                else trouble = (got.firstOrNull()?.exceptionOrNull() as? Exception)?.let(PeopleClient::plain) ?: "This tetnic cannot be reached."
                delay(5_000)
            }
        }
    }
    LaunchedEffect(PeopleLinks.invite) { if (PeopleLinks.invite.isNotBlank()) { pasted = PeopleLinks.invite; PeopleLinks.invite = ""; said = ""; start = Start.Join } }
    // The key a room is opened or joined with: the one chosen here, or else that of the tetnic chosen at the top of the app.
    val key = keys.firstOrNull { it.id == keyId } ?: keys.firstOrNull { it.id == tetUi.selectedTetnicId } ?: keys.firstOrNull()
    val shown = rooms?.firstOrNull { "${it.key.id}|${it.room.id}" == open }
    val openKey = keys.firstOrNull { open.startsWith(it.id + "|") }

    // An invite is good on one tetnic only, and it does not say which: joining asks the chosen key first, then the others.
    fun begin(everyKey: Boolean = false, what: suspend (PeopleClient, TetnicEntry) -> Room) {
        val first = key ?: return
        busy = true; said = ""
        scope.launch {
            var told: Exception? = null
            for (k in if (everyKey) listOf(first) + keys.filter { it.id != first.id } else listOf(first)) {
                try { val r = withContext(Dispatchers.IO) { what(PeopleClient(k), k) }; open = "${k.id}|${r.id}"; start = Start.None; pasted = ""; again++; told = null; break }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { if (told == null) told = e; if ((e as? AdminClient.Refused)?.status != 404) break }
            }
            told?.let { said = PeopleClient.plain(it) }
            busy = false
        }
    }

    val list: @Composable (Modifier) -> Unit = { m ->
        Column(m.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("People", color = Tet.Ink, style = Type.head, modifier = Modifier.weight(1f))
                if (key != null) {
                    SoftButton("Join", icon = TetIcons.Scan, small = true) { start = if (start == Start.Join) Start.None else Start.Join; said = ""; pasted = "" }
                    MainButton("New", icon = TetIcons.Plus, small = true) { start = if (start == Start.New) Start.None else Start.New; said = "" }
                }
            }
            if (key == null) Text("Add an access key first. A chat with people runs on the tetnic of your key.", color = Tet.Muted, style = Type.small)
            if (start == Start.New || start == Start.Join) Column(Modifier.fillMaxWidth().background(Tet.Card, CARD).border(1.dp, Tet.Line, CARD).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (start == Start.New) "Open a room" else "Join a room", color = Tet.Ink, style = Type.h)
                Text(if (start == Start.New) "You get an invite to send to the other. Both of you need a key on the same tetnic." else "Scan the invite, or paste it here.", color = Tet.Muted, style = Type.small)
                if (start == Start.New && keys.size > 1 && key != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("On ${PeopleChat.tetnicWord(key.url)}", color = Tet.Muted, style = Type.small, modifier = Modifier.weight(1f))
                    SoftButton("Other tetnic", small = true) { keyId = keys[(keys.indexOf(key) + 1) % keys.size].id }
                }
                TetField(name, key?.let { PeopleChat.nameFor("", tetUi.myName, it.tokenLabel) }?.takeIf { it.isNotBlank() }?.let { "Your name: $it" } ?: "Your name in the room", Modifier.fillMaxWidth(), words = true) { name = it.take(40) }
                if (start == Start.Join) {
                    TetField(pasted, "Invite", Modifier.fillMaxWidth()) { pasted = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftButton("Scan", Modifier.weight(1f), icon = TetIcons.Camera, small = true) { start = Start.Scan }
                        MainButton("Join", Modifier.weight(1f), small = true, enabled = !busy && PeopleChat.inviteOf(pasted) != null) { PeopleChat.inviteOf(pasted)?.let { code -> begin(everyKey = true) { c, k -> c.join(code, PeopleChat.nameFor(name, tetUi.myName, k.tokenLabel)) } } }
                    }
                } else if (key != null && mayStart[key.id] == false)
                    Text("This key may not start conversations on ${PeopleChat.tetnicWord(key.url)}: an administrator there can give it the messaging role. You can still join a room you are invited to.", color = Tet.Muted, style = Type.small)
                else MainButton("Open", Modifier.fillMaxWidth(), small = true, enabled = !busy) { begin { c, k -> c.open(PeopleChat.nameFor(name, tetUi.myName, k.tokenLabel)) } }
                if (said.isNotBlank()) Text(said, color = Tet.Down, style = Type.small)
            }
            val all = rooms
            when {
                trouble.isNotBlank() && all == null -> Text(trouble, color = Tet.Down, style = Type.small)
                all == null -> Text("Reading your rooms…", color = Tet.Muted, style = Type.small)
                all.isEmpty() && start == Start.None && key != null -> Text("No rooms yet. Open one and send the invite, or join with an invite you got.", color = Tet.Muted, style = Type.small)
            }
            all?.forEach { at ->
                val id = "${at.key.id}|${at.room.id}"
                Row(Modifier.fillMaxWidth().clip(CARD).background(if (id == open && wide) Tet.CardHi else Tet.Card).border(1.dp, Tet.Line, CARD).clickable(onClickLabel = "Open this room") { open = id; start = Start.None }.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(TetIcons.People, if (at.room.others.isEmpty()) Tet.Teal else Tet.Green)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(PeopleChat.title(at.room), color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        // Which machine keeps the room: the list holds rooms of every tetnic on this phone, whichever one is chosen above
                        //.
                        Text("on ${io.vogsphere.tetnic.wallet.wallet.TokenGrant.hostShortName(at.key.url)} · " + PeopleChat.lastLine(at.room), color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    at.room.last?.let { Text(io.vogsphere.tetnic.wallet.ui.components.ago(it.at), color = Tet.Faint, style = Type.tiny) }
                }
            }
        }
    }

    if (start == Start.Scan) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton("Back", small = true) { start = Start.Join }
            QrScanner(onScan = { text -> val code = PeopleChat.inviteOf(text); if (code != null) pasted = code else said = "This is not a chat invite."; start = Start.Join })
        }
        return
    }
    val room: @Composable (Modifier, (() -> Unit)?) -> Unit = { m, back ->
        Box(m) { if (openKey != null) RoomPane(openKey, open.substringAfter('|'), shown?.room, back) { open = ""; again++ } }
    }
    if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        list(Modifier.width(340.dp).fillMaxHeight())
        if (open.isNotBlank()) room(Modifier.weight(1f).fillMaxHeight(), null)
        else Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { Text("Choose a room, or open a new one.", color = Tet.Muted, style = Type.body) }
    }
    else if (open.isNotBlank()) room(Modifier.fillMaxSize()) { open = "" }
    else list(Modifier.fillMaxSize())
}


/** One room: what was said, the invite while it waits for somebody, and the row to write and to send coins. */
@Composable
private fun RoomPane(key: TetnicEntry, roomId: String, first: Room?, onBack: (() -> Unit)?, onGone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember(key.id) { PeopleClient(key) }
    var room by remember(roomId) { mutableStateOf(first) }
    var messages by remember(roomId) { mutableStateOf(listOf<RoomMessage>()) }
    var trouble by remember(roomId) { mutableStateOf("") }
    var said by remember(roomId) { mutableStateOf("") }
    var input by remember(roomId) { mutableStateOf("") }
    var busy by remember(roomId) { mutableStateOf(false) }
    var coins by remember(roomId) { mutableStateOf(false) }
    var asking by remember(roomId) { mutableStateOf(false) }
    var amount by remember(roomId) { mutableStateOf("") }
    var fromAt by remember(roomId) { mutableStateOf(0) }
    var choosing by remember(roomId) { mutableStateOf<RoomMessage?>(null) }
    var toAt by remember(roomId) { mutableStateOf(-1) }
    var leaving by remember(roomId) { mutableStateOf(false) }
    var nudge by remember(roomId) { mutableStateOf(0) }
    // An id is kept while the same thing is tried again, so that what got through unseen is not done twice.
    var idFor by remember(roomId) { mutableStateOf("" to "") }
    fun idOf(what: String): String = if (idFor.first == what) idFor.second else PeopleChat.newId().also { idFor = what to it }

    val life = LocalLifecycleOwner.current
    LaunchedEffect(roomId, nudge) {
        life.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try { val r = withContext(Dispatchers.IO) { client.read(roomId, PeopleChat.since(messages)) }; room = r; messages = PeopleChat.merge(messages, r.messages); trouble = "" }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { trouble = if ((e as? AdminClient.Refused)?.status == 404) "You are not in this room any more." else PeopleClient.plain(e) }
                delay(if (room?.writing.isNullOrEmpty()) 3_000 else 1_000)
            }
        }
    }
    var adding by remember(roomId) { mutableStateOf(false) }
    var naming by remember(roomId) { mutableStateOf(false) }
    var newName by remember(roomId) { mutableStateOf("") }
    // The wallets of this key: those the tetnic keeps pay; any of them, or one on this phone, can be where coins are received.
    val purses = load(key.id, messages.count { it.kind == "payment" }) {
        val kept = WalletClient(key).payable().wallets.filter { it.keptBy == KeptBy.Tetnic && it.mine }
        kept to (kept + runCatching { PhoneWallets(context).of(key) }.getOrDefault(emptyList()))
    }
    val kept = purses.value?.first.orEmpty(); val mine = purses.value?.second.orEmpty()
    val from = kept.getOrNull(fromAt.coerceIn(0, (kept.size - 1).coerceAtLeast(0)))
    val r = room
    var toBy by remember(roomId) { mutableStateOf("") }
    val payees = r?.people.orEmpty().filter { it.address != null }
    val me = r?.me; val other = payees.firstOrNull { it.by == toBy } ?: payees.firstOrNull() ?: r?.people?.firstOrNull()
    val receive = mine.getOrNull(toAt) ?: mine.firstOrNull { it.address == me?.address } ?: mine.firstOrNull()

    fun act(done: () -> Unit = {}, what: suspend () -> Unit) {
        busy = true; said = ""
        scope.launch {
            try { what(); idFor = "" to ""; done() }
            catch (e: CancellationException) { throw e }
            catch (e: UnlockDeclinedException) { said = "Nothing was sent." }
            catch (e: UnlockNotSetupException) { said = e.message ?: "Set a screen lock on this phone first." }
            catch (e: Exception) { said = PeopleClient.plain(e); if (!PeopleClient.keepsId(e)) idFor = "" to "" }
            busy = false; nudge++
        }
    }
    fun pay(request: RoomMessage?, minor: Long) {
        val w = from
        if (w == null) { said = "You need a wallet kept by this tetnic to pay here. Make one under Wallet."; return }
        val id = idOf("pay|${request?.n}|$minor|${w.address}|${other?.by}")
        val to = other?.by?.takeIf { payees.size > 1 }
        val whom = request?.from ?: other?.name ?: "the other"
        act({ coins = false; amount = "" }) {
            if (!PhoneUnlock.confirm(context as FragmentActivity, "Send ${PeopleChat.coins(minor)} coins", "To $whom, from ${w.name}")) throw UnlockDeclinedException("Nothing was sent.")
            val m = withContext(Dispatchers.IO) { if (request != null) client.payRequest(roomId, w.address, request.n, id) else client.pay(roomId, w.address, minor, id, to) }
            messages = PeopleChat.merge(messages, listOf(m))
        }
    }
    fun showTo(p: Purse) = act { room = withContext(Dispatchers.IO) { client.show(roomId, p.address) } }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val named: @Composable (Modifier) -> Unit = { m ->
            Column(m.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Change your name in this room") { naming = !naming; newName = r?.me?.name.orEmpty().take(40); said = "" }) {
                Text(r?.let(PeopleChat::title) ?: "Room", color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("on ${io.vogsphere.tetnic.wallet.wallet.TokenGrant.hostShortName(key.url)}" + (r?.members?.filter { it.here && !it.isModel }?.joinToString(", ") { if (it.me) "${it.name} (you)" else it.name }?.let { " · $it" } ?: ""), color = Tet.Muted, style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onBack != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftButton("Back", small = true, onClick = onBack)
            named(Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, if (onBack != null) Alignment.End else Alignment.Start), verticalAlignment = Alignment.CenterVertically) {
            if (onBack == null) named(Modifier.weight(1f))
            SoftButton("Model", icon = TetIcons.Chip, small = true, color = if (adding) Tet.Teal else Tet.Ink) { adding = !adding; said = "" }
            if (r != null && r.invite == null && r.people.isEmpty()) SoftButton("Invite", icon = TetIcons.Plus, small = true, enabled = !busy) { act { room = withContext(Dispatchers.IO) { client.invite(roomId) } } }
            SoftButton(if (leaving) "Really leave?" else "Leave", small = true, color = if (leaving) Tet.Down else Tet.Muted, enabled = !busy) {
                if (!leaving) leaving = true else act({ onGone() }) { withContext(Dispatchers.IO) { client.leave(roomId) } }
            }
        }
        if (trouble.isNotBlank()) Text(trouble, color = Tet.Down, style = Type.small)
        // The models in the room: drawn as their own kind of member, with who pays for them. Anyone can take one out.
        r?.models?.forEach { m ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill(m.name, icon = TetIcons.Chip, kind = PillKind.Ok)
                Text(if (m.pays) "You pay for its answers. Write @${m.name} to ask it." else "${m.addedBy.ifBlank { "Somebody" }} pays. Write @${m.name} to ask it.", color = Tet.Muted, style = Type.tiny, modifier = Modifier.weight(1f), maxLines = 2)
                SoftButton("Remove", small = true, color = Tet.Muted, enabled = !busy) { act { room = withContext(Dispatchers.IO) { client.removeModel(roomId, m.by) } } }
            }
        }
        if (naming) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TetField(newName, "Your name in this room", Modifier.weight(1f), words = true) { newName = it.take(40) }
            MainButton("Save", small = true, enabled = !busy && newName.isNotBlank()) { act({ naming = false }) { room = withContext(Dispatchers.IO) { client.rename(roomId, newName.trim()) } } }
        }
        if (adding) Column(Modifier.fillMaxWidth().background(Tet.Card, CARD).border(1.dp, Tet.Line, CARD).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Add a model", color = Tet.Ink, style = Type.h)
            Text("It answers when a message names it with @, or when you are alone with it. Its answers are paid from your key, like your own chats.", color = Tet.Muted, style = Type.small)
            val offered = load(key.id, "models") { client.models() }
            val list = offered.value
            when {
                offered.error != null -> Text(offered.error, color = Tet.Down, style = Type.small)
                list == null -> Text("Reading the models…", color = Tet.Muted, style = Type.small)
                list.isEmpty() -> Text("This tetnic offers no model now.", color = Tet.Muted, style = Type.small)
            }
            list?.forEach { m ->
                val there = r?.models?.any { it.model == m.id } == true
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Tet.CardHi).clickable(enabled = !busy && !there, onClickLabel = "Add this model") {
                        act({ adding = false }) { room = withContext(Dispatchers.IO) { client.addModel(roomId, m.id) } } }.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(TetIcons.Chip, null, tint = Tet.Teal, modifier = Modifier.size(18.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.id, color = if (there) Tet.Muted else Tet.Ink, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (there) "in this room" else PeopleChat.whereWords(m), color = Tet.Faint, style = Type.tiny)
                    }
                }
            }
        }

        val listState = rememberLazyListState()
        LaunchedEffect(messages.size) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size) }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val most = minOf(maxWidth * 0.88f, 640.dp)
            LazyColumn(Modifier.fillMaxSize(), state = listState, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item("top") {
                    val code = r?.invite
                    if (code != null) InviteCard(code)
                    else if (r != null && messages.isEmpty()) Text(if (r.others.isEmpty()) "Nobody else is here." else "Say hello.", color = Tet.Muted, style = Type.small, modifier = Modifier.padding(vertical = 12.dp))
                }
                items(messages, key = { it.n }) { m -> Bubble(m, most, canPay = !busy) { choosing = m; said = "" } }
            }
        }

        // The wallet chooser for a request: every wallet this key may pay from in this
        // room's group, with what it holds. One that holds too little is shown but cannot be chosen, and says why.
        choosing?.let { req ->
            val need = req.amount ?: 0
            androidx.activity.compose.BackHandler { choosing = null }
            Column(Modifier.fillMaxWidth().background(Tet.Card, CARD).border(1.dp, Tet.Line, CARD).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Pay ${PeopleChat.coins(need)} coins to ${req.from.ifBlank { "them" }} from", color = Tet.Ink, style = Type.small)
                when {
                    purses.value == null -> Text(purses.error ?: "Reading your wallets…", color = Tet.Muted, style = Type.small)
                    kept.isEmpty() -> Text("You have no wallet that this tetnic keeps, so nothing can pay here yet. Make one under Wallet > New wallet > Kept by this tetnic.", color = Tet.Warn, style = Type.small)
                    else -> kept.forEachIndexed { i, w ->
                        val enough = w.balance >= need
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = enough && !busy) { fromAt = i; choosing = null; pay(req, need) }
                            .background(if (enough) Tet.Teal.copy(alpha = 0.10f) else androidx.compose.ui.graphics.Color.Transparent).padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(w.name, color = if (enough) Tet.Ink else Tet.Faint, style = Type.small)
                                Text("Kept by ${w.tetnic}" + if (enough) "" else " · holds too little", color = Tet.Muted, style = Type.tiny)
                            }
                            Text("${PeopleChat.coins(w.balance)} coins", color = if (enough) Tet.Ink else Tet.Faint, style = Type.small)
                        }
                    }
                }
                if (kept.isNotEmpty() && kept.none { it.balance >= need }) Text("None of your wallets here holds ${PeopleChat.coins(need)} coins.", color = Tet.Warn, style = Type.small)
                Text("This room is on ${io.vogsphere.tetnic.wallet.wallet.TokenGrant.hostShortName(key.url)}: only wallets of its group can pay here.", color = Tet.Faint, style = Type.tiny)
                SoftButton("Cancel", small = true) { choosing = null }
            }
        }
        if (coins) Column(Modifier.fillMaxWidth().background(Tet.Card, CARD).border(1.dp, Tet.Line, CARD).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Segments(listOf("Send coins", "Request coins"), if (asking) 1 else 0, Modifier.fillMaxWidth()) { asking = it == 1; said = "" }
            val minor = minorOf(amount)
            FieldRow(if (asking) "Ask for" else "Amount", amount, "coins", number = true) { amount = it }
            if (amount.isNotBlank() && minor == null) Text("Write an amount like 1000 or 12.5", color = Tet.Down, style = Type.small)
            if (asking) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (receive == null) "You have no wallet in this group yet. Make one under Wallet." else "Into ${receive.name}" + (if (receive.keptBy == KeptBy.Phone) " (on this phone)" else "") + if (me?.address == receive.address) ", shown to the room" else "",
                        color = Tet.Muted, style = Type.small, modifier = Modifier.weight(1f))
                    if (mine.size > 1) SoftButton("Other", small = true) { toAt = (mine.indexOf(receive) + 1) % mine.size }
                    if (receive != null && me?.address != receive.address) SoftButton("Show", small = true, enabled = !busy) { showTo(receive) }
                }
                MainButton(if (minor != null) "Ask for ${PeopleChat.coins(minor)} coins" else "Ask", Modifier.fillMaxWidth(), small = true, enabled = !busy && minor != null && minor > 0 && receive != null) {
                    val what = input.trim(); val id = idOf("ask|$minor|$what")
                    act({ coins = false; amount = ""; input = "" }) {
                        val m = withContext(Dispatchers.IO) { if (me?.address != receive!!.address) client.show(roomId, receive.address); client.request(roomId, id, minor!!, what) }
                        messages = PeopleChat.merge(messages, listOf(m))
                    }
                }
                Text("What you wrote below goes with it as the reason.", color = Tet.Faint, style = Type.tiny)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(when {
                        purses.value == null -> purses.error ?: "Reading your wallets…"
                        from == null -> "You need a wallet kept by this tetnic to pay here. Make one under Wallet."
                        else -> "From ${from.name}, ${PeopleChat.coins(from.balance)} coins"
                    }, color = Tet.Muted, style = Type.small, modifier = Modifier.weight(1f))
                    if (kept.size > 1) SoftButton("Other", small = true) { fromAt = (fromAt + 1) % kept.size }
                }
                if (payees.size > 1 && other != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("To ${other.name}", color = Tet.Muted, style = Type.small, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    SoftButton("Other", small = true) { toBy = payees[(payees.indexOf(other) + 1) % payees.size].by }
                }
                val ready = other?.address != null
                if (r != null && !ready) Text(if (other == null) "Nobody else is in this room yet." else "${other.name} has not shown where to receive coins yet. Ask them to tap Coins, Request coins, Show.", color = Tet.Warn, style = Type.small)
                val tooMuch = minor != null && from != null && minor > from.balance
                if (tooMuch) Text("That is more than this wallet holds.", color = Tet.Down, style = Type.small)
                MainButton(if (minor != null && other != null) "Send ${PeopleChat.coins(minor)} coins to ${other.name}" else "Send", Modifier.fillMaxWidth(), icon = TetIcons.Send, small = true,
                    enabled = !busy && ready && from != null && minor != null && minor > 0 && !tooMuch) { pay(null, minor!!) }
            }
        }
        if (said.isNotBlank()) Text(said, color = Tet.Down, style = Type.small)
        PeopleChat.writingLine(r).let { if (it.isNotBlank()) Text(it, color = Tet.Teal, style = Type.small) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftButton("Coins", icon = TetIcons.Coins, small = true, color = if (coins) Tet.Green else Tet.Ink) { coins = !coins; said = "" }
            TetField(input, "Message", Modifier.weight(1f), words = true) { input = it.take(4000) }
            MainButton("Send", icon = TetIcons.Send, small = true, enabled = !busy && input.isNotBlank()) {
                val text = input.trim(); val id = idOf("say|$text")
                act({ input = "" }) { val m = withContext(Dispatchers.IO) { client.send(roomId, id, text) }; messages = PeopleChat.merge(messages, listOf(m)) }
            }
        }
    }
}

@Composable
private fun InviteCard(code: String) {
    val context = LocalContext.current
    val link = PeopleChat.inviteLink(code)
    Column(Modifier.fillMaxWidth().background(Tet.Card, CARD).border(1.dp, Tet.Line, CARD).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Invite", color = Tet.Ink, style = Type.h)
        Text("Send this to the other, or let them scan it. It works once.", color = Tet.Muted, style = Type.small)
        QrPicture(link, Modifier.size(190.dp))
        Text(code.chunked(4).joinToString(" "), color = Tet.Ink, style = Type.mono)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SoftButton("Copy", Modifier.weight(1f), icon = TetIcons.Copy, small = true) { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("chat invite", link)) }
            MainButton("Share", Modifier.weight(1f), icon = TetIcons.Share, small = true) { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null)) }
        }
    }
}

/** A message: mine on the right. A payment and a request are cards of their own, so that they are never taken for words somebody typed. */
@Composable
private fun Bubble(m: RoomMessage, most: androidx.compose.ui.unit.Dp, canPay: Boolean, onPay: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    // A line of the room itself (a model that could not answer, and why): in the middle, not a bubble.
    if (m.kind == "note") { Text(m.text, color = Tet.Muted, style = Type.small, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp)); return }
    Row(Modifier.fillMaxWidth(), if (m.mine) Arrangement.End else Arrangement.Start) {
        Column(Modifier.widthIn(max = most), verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start) {
            if (m.model) Row(Modifier.padding(start = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(TetIcons.Chip, "Model", tint = Tet.Teal, modifier = Modifier.size(12.dp))
                Text(m.from, color = Tet.Teal, style = Type.tiny)
            }
            else if (!m.mine) Text(m.from, color = Tet.Faint, style = Type.tiny, modifier = Modifier.padding(start = 6.dp))
            when (m.kind) {
                "payment" -> Row(Modifier.clip(shape).background(Tet.Card).border(1.dp, if (m.state == "never") Tet.Down else Tet.Green, shape).padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(TetIcons.Coins, if (m.state == "never") Tet.Down else Tet.Green)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (m.mine) "You sent" else "${m.from} sent you", color = Tet.Muted, style = Type.small)
                        Text("${PeopleChat.coins(m.amount)} coins", color = Tet.Ink, style = Type.head)
                        Pill(PeopleChat.stateWords(m), icon = if (m.state == "paid") TetIcons.Check else null, kind = when (m.state) { "paid" -> PillKind.Ok; "never" -> PillKind.Bad; else -> PillKind.Warn })
                    }
                }
                "request" -> Column(Modifier.clip(shape).background(Tet.Card).border(1.dp, if (m.paid) Tet.Line else Tet.Warn, shape).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (m.mine) "You ask for" else "${m.from} asks for", color = Tet.Muted, style = Type.small)
                    Text("${PeopleChat.coins(m.amount)} coins", color = Tet.Ink, style = Type.head)
                    if (m.text.isNotBlank()) Text(m.text, color = Tet.Ink, style = Type.body)
                    when {
                        m.paid -> Pill("Paid", icon = TetIcons.Check, kind = PillKind.Ok)
                        m.mine -> Pill("Not paid yet")
                        else -> MainButton("Pay ${PeopleChat.coins(m.amount)}", icon = TetIcons.Send, small = true, enabled = canPay, onClick = onPay)
                    }
                }
                else -> Text(m.text, color = Tet.Ink, style = Type.body,
                    modifier = Modifier.clip(shape).background(if (m.mine) Tet.AccentSoft else Tet.Card).then(if (!m.mine) Modifier.border(1.dp, if (m.model) Tet.Teal.copy(alpha = 0.55f) else Tet.Line, shape) else Modifier).padding(horizontal = 15.dp, vertical = 11.dp))
            }
            Text(io.vogsphere.tetnic.wallet.ui.components.ago(m.at), color = Tet.Faint, style = Type.tiny, modifier = Modifier.padding(horizontal = 6.dp))
        }
    }
}
