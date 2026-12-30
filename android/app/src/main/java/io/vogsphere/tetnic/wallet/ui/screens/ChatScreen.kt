package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import io.vogsphere.tetnic.wallet.wallet.Runners
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.Memory
import io.vogsphere.tetnic.wallet.ui.components.Dots
import io.vogsphere.tetnic.wallet.ui.components.Pill
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.vogsphere.tetnic.wallet.data.ChatState
import io.vogsphere.tetnic.wallet.data.TetnicsState
import io.vogsphere.tetnic.wallet.data.chatLine
import io.vogsphere.tetnic.wallet.ui.components.ChartCard
import io.vogsphere.tetnic.wallet.ui.components.GroupEmblem
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.MarkdownText
import io.vogsphere.tetnic.wallet.ui.components.QuietCard
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.listWidth
import io.vogsphere.tetnic.wallet.ui.components.tour
import io.vogsphere.tetnic.wallet.ui.theme.Mono
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.APP_SHOW_CHART
import io.vogsphere.tetnic.wallet.wallet.AppToolExecutor
import io.vogsphere.tetnic.wallet.wallet.AppTools
import io.vogsphere.tetnic.wallet.wallet.ChatClient
import io.vogsphere.tetnic.wallet.wallet.ChatError
import io.vogsphere.tetnic.wallet.wallet.ChatMsg
import io.vogsphere.tetnic.wallet.wallet.ToolOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * DSH-like completions chat. Streaming /v1/chat/completions against the paired tetnic
 * with the user token. Agent chooser from /v1/models. Command grammar passes through as text.
 * Conversation list stored locally. The tetnic selection is the app-wide [TetnicsState] (Claude, #3,
 * 2026-12-15), shown by the TetnicBar above every screen — the chat no longer repeats it (version 9).
 *
 * M-33 (Claude, 2026-12-16): the prototype's parts — chat bubbles (.msg: mine accent-soft on the
 * right, the agent's on a surface card on the left), one growing input line in a pill field with a
 * round send button, and H: a failure is one sentence plus "Try again", with the raw detail behind a
 * tap — the chat never shows raw JSON on its own.
 *
 * Version 9 (Claude, 2026-12-16): the header is one quiet row — the agent as a small pill with the
 * arrow, the conversation list behind an icon. And when an answer has not begun after 20 seconds, the
 * thinking line says the model is busy with another long question and counts the seconds; the round
 * button becomes Stop. No error, no new attempt by itself.
 */
@Composable
fun ChatScreen(
    state: ChatState = viewModel(),
    onMemory: (String) -> Unit = {},
    tetnicsState: TetnicsState = viewModel(),
    wide: Boolean = false,
    onScan: () -> Unit = {},
) {
    val ui by state.ui.collectAsState()
    val tetUi by tetnicsState.ui.collectAsState()
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    // Deep thinking is per question, so it is remembered with the input, not with the conversation.
    var deepThink by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var routing by remember { mutableStateOf(false) }
    var loadingKey by remember { mutableStateOf(false) }
    var didLoad by remember { mutableStateOf(false) }
    var showConvMenu by remember { mutableStateOf(false) }
    var showDetail by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableStateOf(0) }

    // Scroll-to-end (Claude, 2026-12-17): "follow" is its own state, not worked out
    // from the position after the new text already has its height. The person sends or taps the arrow ->
    // follow = true; the person starts dragging -> follow = false; when the scrolling comes to rest at the
    // bottom -> follow = true again; new content height while following -> stick to the bottom.
    val scrollState = rememberScrollState()
    var follow by remember { mutableStateOf(true) }
    // The person starts dragging (collectIsDraggedAsState is true between drag start and stop): stop
    // following, so a reader who scrolled up to read is left alone.
    val isDragged by scrollState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isDragged) { if (isDragged) follow = false }
    // The scrolling comes to rest at the bottom: follow again.
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.canScrollForward }.collect { canForward ->
            if (!canForward) follow = true
        }
    }
    // New content height while following: stick to the bottom. This replaces the two effects the first
    // attempt had — it asks the position only for "follow", never "are we at the end", so it keeps
    // following through the first growth of a long answer instead of stopping there.
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.maxValue }.collect { max ->
            if (follow) scrollState.scrollTo(max)
        }
    }

    val selectedTetnic = tetUi.tetnics.firstOrNull { it.id == tetUi.selectedTetnicId }

    // The sentence for a failure (Claude, 2026-12-17, point B): a 401/403 means the key was refused when a key
    // was really sent, but this phone has no key at all when the tetnic's token is blank — say so and offer to
    // add one instead of claiming a token was refused.
    fun errorSentence(e: Exception): String {
        val hadKey = !selectedTetnic?.token.isNullOrBlank()
        if (hadKey) io.vogsphere.tetnic.wallet.ui.components.KeyTrouble.tell((e as? ChatClient.ChatException)?.status)
        return if (e is ChatClient.ChatException && (e.status == 401 || e.status == 403))
            ChatError.authSentence(e, hadKey)
        else ChatError.sentence(e)
    }

    /**
     * The app's tool runner for the chat (mobile-app design §1): `app_show_chart` parses its arguments,
     * draws the chart in the conversation and answers "shown"; anything wrong answers what was wrong, so
     * the model can repair the call. A call that is not an app tool of this device is answered "not run" —
     * the tetnic answers its own methods inside the completion, but a call that arrives here cannot be run,
     * and saying so keeps the conversation well formed (design §1, the mixed-step limit).
     */
    fun appToolExecutor(chat: String, agent: String): AppToolExecutor = AppToolExecutor { name, args ->
        when (name) {
            APP_SHOW_CHART -> {
                val parsed = AppTools.parseChartArguments(args)
                val spec = parsed.spec
                if (spec == null) ToolOutcome(parsed.error ?: "$APP_SHOW_CHART: the arguments could not be read.")
                else {
                    state.viewModelScope.launch { state.appendChartsToLast(chat, listOf(spec), agent) }
                    ToolOutcome("shown", spec)
                }
            }
            else -> ToolOutcome(
                "Not run: '$name' is not an app tool of this device. " +
                        "The app offers: $APP_SHOW_CHART. If you still need it, call it again on its own.")
        }
    }

    // Fetch agents when the selected tetnic changes; clear stale agents first so a send cannot go to
    // the previous tetnic's agent while the new list loads. H: one sentence on failure, detail behind a tap.
    fun fetchAgents() {
        scope.launch {
            state.setAgents(emptyList())
            val tetnic = selectedTetnic ?: return@launch
            try {
                val client = ChatClient(tetnic.url, tetnic.token)
                val agents = withContext(Dispatchers.IO) { client.models() }
                state.setAgents(agents)
                state.setError(null)
            } catch (e: CancellationException) {
                throw e // leaving the tab mid-fetch is not a failure (fault 2)
            } catch (e: Exception) {
                state.setError(errorSentence(e), e.message)
                state.retry = { fetchAgents() }
            }
        }
    }

    LaunchedEffect(tetUi.selectedTetnicId) { fetchAgents() }

    // Version 9: while an answer streams, count the seconds so the 20-second "still waiting" line can
    // show. Restarted whenever streaming starts or stops.
    LaunchedEffect(ui.streaming) {
        if (!ui.streaming) return@LaunchedEffect
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - state.ui.value.askedAt) / 1000).toInt()
            delay(1_000)
        }
    }

    // Send one turn. H: same — one sentence on failure, raw detail behind a tap, "Try again" re-runs it.
    fun doSend(agent: String, userMsg: String) {
        val tetnic = selectedTetnic ?: return
        if (agent.isBlank() || userMsg.isBlank()) return
        state.setAsked(System.currentTimeMillis())
        elapsedSec = 0
        // Scroll-to-end (Claude, 2026-12-17): the person's own question must be in view the moment they
        // send it, whatever the length of the answer before it. follow = true makes the height effect below
        // stick to the bottom as the new turn lays out.
        follow = true
        val chat = state.addMessage("user", userMsg)
        state.setStreaming(true)
        state.setError(null)
        // Add assistant placeholder
        state.addMessage("assistant", "")
        // Read the flow directly: `ui` can be a frame stale right after addMessage, and the new
        // user message must be in the history the tool loop starts from — the same direct read
        // the streaming callback below makes.
        val flow = state.messagesOf(chat).filter { it.content.isNotBlank() }.map { ChatMsg(it.role, it.content) }
        val deepThinkForThisQuestion = deepThink
        deepThink = false           // per question: the switch goes off once the question is on its way
        state.answering = state.viewModelScope.launch {
            try {
                val client = ChatClient(tetnic.url, tetnic.token)
                withContext(Dispatchers.IO) {
                    // Tool loop (design §1): the app's tools ride with the request; while the
                    // answer ends in finish_reason tool_calls the app tools run here and the
                    // request goes again — at most 8 rounds for this question.
                    client.streamChatTools(agent, flow, deepThinking = deepThinkForThisQuestion, onToken = { token ->
                        // On Main, which is single-threaded, so that the pieces land in order.
                        state.viewModelScope.launch { state.appendToLast(chat, token) }
                    }, executor = appToolExecutor(chat, agent))
                }
            } catch (e: CancellationException) {
                throw e // Stop: what is there stays, and it is not a failure
            } catch (e: Exception) {
                // Fault 3: at the error only an EMPTY answer bubble is taken away — a half-written answer
                // stays on the screen, so losing the connection mid-read does not lose the text. The retry
                // below looks at what is actually there and removes just the question, then re-sends it once.
                if (state.messagesOf(chat).lastOrNull()?.content.isNullOrEmpty()) state.removeLastMessage(chat)
                state.setError(errorSentence(e), e.message)
                state.retry = {
                    // Look at what is there, not a count: drop the failed answer bubble (empty or
                    // half-written), then the question, and re-send the question once.
                    state.selectConversation(chat)
                    if (state.messagesOf(chat).lastOrNull()?.role == "assistant") state.removeLastMessage(chat)
                    if (state.messagesOf(chat).lastOrNull()?.role == "user") state.removeLastMessage(chat)
                    doSend(agent, userMsg)
                }
            } finally {
                state.keep()
                state.setStreaming(false)
            }
        }
    }

    // What was written during an answer goes out once that answer is finished. After a failure it waits for "Try again".
    LaunchedEffect(ui.streaming, ui.waiting, ui.error) {
        if (!ui.streaming && ui.error == null && ui.waiting != null && ui.selectedAgent.isNotBlank()) doSend(ui.selectedAgent, state.takeQueued())
    }

    val talk: @Composable (Modifier) -> Unit = { room -> Column(room.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ---- Who answers, on which tetnic; the prototype's head with one quiet button. ----
        val hasKey = selectedTetnic?.token?.isNotBlank() == true
        // Routed by the model that was chosen (model@tetnic), or by a `!route` said in this conversation.
        val routedTo = ui.selectedAgent.substringAfter('@', "").ifBlank { Runners.routedIn(ui.messages.map { it.role to it.content }).orEmpty() }
        // Jag reads the page through these words: who answers, where it thinks, how much is on the screen.
        val agentWords = (agentName(ui.selectedAgent).ifBlank { "No model chosen" }) + when {
            selectedTetnic == null -> ", no tetnic yet"
            routedTo.isNotBlank() -> ", on $routedTo"
            else -> ", on ${selectedTetnic.tokenLabel}"
        }
        Row(Modifier.fillMaxWidth().tour("agent", says = agentWords), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(agentName(ui.selectedAgent).ifBlank { "Chat" }, color = Tet.Ink, style = Type.head, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(when { selectedTetnic == null -> "no tetnic yet"; routedTo.isNotBlank() -> "on $routedTo, asked through ${selectedTetnic.tokenLabel}"; else -> "on ${selectedTetnic.tokenLabel}" },
                    color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!wide && ui.conversations.isNotEmpty()) Box(Modifier.tour("chats", says = "${ui.conversations.size} earlier chats")) {
                RoundIcon(TetIcons.Chat, "Earlier chats") { showConvMenu = true }
                DropdownMenu(expanded = showConvMenu, onDismissRequest = { showConvMenu = false }, shape = RoundedCornerShape(18.dp), containerColor = Tet.CardHi) {
                    ui.conversations.sortedByDescending { it.createdAt }.forEach { c ->
                        DropdownMenuItem(text = { Column { Text(c.title.ifBlank { "Untitled" }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(chatLine(c, System.currentTimeMillis()), color = Tet.Muted, style = Type.small, maxLines = 1) } }, onClick = { state.selectConversation(c.id); showConvMenu = false })
                    }
                }
            }
            if (hasKey) SoftButton("Change", Modifier.semantics { contentDescription = "Who answers" }, small = true) { choosing = true }
        }
        // Where it thinks: on this tetnic, or on the one the question is routed to.
        if (hasKey && ui.selectedAgent.isNotBlank()) Pill((if (routedTo.isBlank()) "Thinks here" else "Thinks on $routedTo") + if (wide) "" else " · routes",
            // Unfolded, the routes stand under the chats on the left; on a phone the pill opens them.
            Modifier.align(Alignment.CenterHorizontally).tour("thinks", says = if (routedTo.isBlank()) "Thinks here" else "Thinks on $routedTo")
                .then(if (wide) Modifier else Modifier.clip(CircleShape).clickable(onClickLabel = "Where this chat thinks") { routing = true }), icon = if (routedTo.isBlank()) TetIcons.Chip else TetIcons.Route)

        // ---- Messages: the prototype's bubbles — mine on the right (accent-soft), the agent's on the left. ----
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().tour("messages", says = "${ui.messages.count { it.content.isNotBlank() }} messages in this chat")) {
            val maxBubble = minOf(maxWidth * 0.88f, 640.dp)
            if (ui.messages.isEmpty()) EmptyChat(selectedTetnic?.token.isNullOrBlank(), ui.selectedAgent, onScan) { input = it }
            // The scroll effects live above (keyed on scrollState): follow = true sticks to the bottom as
            // content grows; a drag stops following; resting at the bottom resumes it.
            // Only with messages: an empty list on top would take the taps meant for the first questions.
            else Column(
                Modifier.fillMaxSize().verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ui.messages.forEach { msg ->
                    val isMe = msg.role == "user"
                    val shape = if (isMe)
                        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)
                    else
                        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp)
                    // The assistant placeholder is empty while the answer streams. Version 9: once 20
                    // seconds have passed with no word, the thinking line says the model is busy and counts
                    // the seconds — no error, no new attempt by itself. Stop stays in reach below.
                    val display = msg.content.ifEmpty {
                        val awaited = ui.streaming && msg === ui.messages.last()
                        if (awaited && elapsedSec >= 20)
                            "Still waiting. The model is busy with another long question. (${elapsedSec}s)"
                        else if (awaited) " "
                        else ""
                    }
                    if (display.isEmpty() && msg.charts.isEmpty()) return@forEach
                    Row(Modifier.fillMaxWidth(), if (isMe) Arrangement.End else Arrangement.Start) {
                        Column(Modifier.widthIn(max = maxBubble)) {
                            Column(
                                Modifier.clip(shape)
                                    .background(if (isMe) Tet.AccentSoft else Tet.Card)
                                    .then(if (!isMe) Modifier.border(1.dp, Tet.Line, shape) else Modifier)
                                    .padding(horizontal = 15.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                // Claude, 2026-12-17: the agent's answer draws its simple markdown; the
                                // person's own message stays exactly as typed.
                                if (isMe) Text(display, color = Tet.Ink, style = Type.body)
                                else if (msg.content.isEmpty() && display.isNotEmpty()) { Dots(); if (display.isNotBlank()) Text(display, color = Tet.Muted, style = Type.small) }
                                else Runners.splitOffer(display).let { (words, offer) ->
                                    io.vogsphere.tetnic.wallet.ui.components.WithLinks(onMemory) { MarkdownText(words) }
                                    // The line `!yes` reads back: there, but not for people.
                                    if (offer != null) Text(offer, color = Tet.Faint, style = Type.tiny)
                                }
                                // Charts the app drew for this turn (design §1): inside the chat, in a frame
                                // that says who drew them; nothing in a chart is tappable.
                                msg.charts.forEach { spec ->
                                    ChartCard(spec, drewBy = msg.drewBy.ifBlank { ui.selectedAgent })
                                }
                            }
                        }
                    }
                }
            }
            // Scroll-to-end (Claude, 2026-12-17): when the reader has stopped following and there is
            // newer content below them, a small round arrow-down sits bottom-right above the input;
            // tapping it follows again and jumps to the bottom. Hidden once they are following at the end.
            if (!follow && scrollState.canScrollForward) {
                Box(
                    Modifier.align(Alignment.BottomEnd)
                        .padding(end = 4.dp, bottom = 4.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Tet.CardHi, CircleShape)
                        .border(1.dp, Tet.Line, CircleShape)
                        .clickable {
                            follow = true
                            scope.launch { scrollState.scrollTo(Int.MAX_VALUE) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        TetIcons.Down, "Scroll to the latest",
                        tint = Tet.Teal, modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        // ---- H: one sentence + "Try again"; the raw failure detail only behind a tap. ----
        ui.error?.let { err ->
            QuietCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(err, color = Tet.Down, style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (err == ChatError.NO_KEY) {
                            // Claude, 2026-12-17, point B: no key yet — retrying cannot help, so offer to add
                            // one by QR. The host wires onScan to the add-tetnic destination.
                            MainButton("Scan a code", Modifier.padding(top = 6.dp), icon = TetIcons.Scan, small = true) { showDetail = false; onScan() }
                        } else {
                            if (err == ChatError.EMPTY_TOKEN && hasKey) MainButton("Load", Modifier.padding(top = 6.dp, end = 6.dp), icon = TetIcons.Plus, small = true) { showDetail = false; loadingKey = true }
                            TextButton(onClick = { showDetail = false; state.retry?.invoke() }) {
                                Text("Try again", color = Tet.Green, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        TextButton(onClick = { showDetail = !showDetail }) {
                            Text(if (showDetail) "Hide details" else "Details", color = Tet.Muted,
                                 style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (showDetail && !ui.errorDetail.isNullOrBlank()) {
                        Text(ui.errorDetail!!, color = Tet.Muted,
                             style = MaterialTheme.typography.labelSmall.copy(fontFamily = Mono))
                    }
                }
            }
        }

        ui.waiting?.let { q ->
            Row(Modifier.fillMaxWidth().padding(start = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Goes out when the answer is finished", color = Tet.Muted, style = Type.small)
                    Text(q, color = Tet.Ink, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                SoftButton("Take back", small = true) { input = listOf(state.takeQueued(), input).filter { it.isNotBlank() }.joinToString("\n") }
            }
        }

        // ---- Input: one growing line in a pill field, with a round send button (.field + .btn.main.round). ----
        Row(
            Modifier.fillMaxWidth()
                .tour("input", says = if (ui.selectedAgent.isBlank()) "No model chosen yet" else "Write to ${agentName(ui.selectedAgent)}")
                .clip(RoundedCornerShape(27.dp)).background(Tet.CardHi)
                .border(1.dp, Tet.Line, RoundedCornerShape(27.dp))
                .heightIn(min = 58.dp)
                .padding(start = if (wide) 18.dp else 5.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!wide) Box(Modifier.size(48.dp).clip(CircleShape).clickable { state.newConversation() }, contentAlignment = Alignment.Center) { Icon(TetIcons.Plus, "New chat", tint = Tet.Muted, modifier = Modifier.size(22.dp)) }
            // Deep thinking: the request field, not the command — a button is not a person typing (Claude, 12-20).
            // A small round button like the plus, filled when on: a Material checkbox with a label takes the width
            // from the question on a 360 dp phone and is not our look.
            Box(Modifier.size(48.dp).clip(CircleShape)
                    .semantics { contentDescription = if (deepThink) "Deep thinking on" else "Deep thinking off" }
                    .clickable { deepThink = !deepThink }, contentAlignment = Alignment.Center)
            {
                Icon(TetIcons.Pulse, contentDescription = null, tint = if (deepThink) Tet.Green else Tet.Faint,
                        modifier = Modifier.size(22.dp))
            }
            BasicTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                textStyle = Type.body.copy(color = Tet.Ink),
                cursorBrush = SolidColor(Tet.Green),
                maxLines = 5,   // the line grows with a longer question
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (input.isEmpty()) {
                            Text(if (ui.selectedAgent.isBlank()) "Write a message" else "Write to ${agentName(ui.selectedAgent)}", color = Tet.Faint, style = Type.body, maxLines = 1)
                        }
                        inner()
                    }
                },
            )
            Spacer(Modifier.width(6.dp))
            // Stop stands beside Send, never in its place: a message can be written and sent at any time.
            if (ui.streaming) Box(
                Modifier.size(48.dp).clip(CircleShape).background(Tet.Card).border(1.dp, Tet.Line, CircleShape).clickable { state.answering?.cancel() }.semantics { contentDescription = "Stop the answer" },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(Tet.Down)) }
            if (ui.streaming) Spacer(Modifier.width(6.dp))
            run {
                val canSend = input.isNotBlank() && selectedTetnic != null && ui.selectedAgent.isNotBlank()
                val sendShape = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    // As in the concept: the round button is always lit; it only does something when there is something to send.
                    .background(Tet.cta, CircleShape)
                    .then(if (canSend) Modifier.clickable { val text = input.trim(); input = ""; if (ui.streaming) state.queue(text) else doSend(ui.selectedAgent, text) } else Modifier)
                Box(sendShape, contentAlignment = Alignment.Center) {
                    Icon(TetIcons.Send, "Send", tint = Tet.OnMain, modifier = Modifier.size(20.dp))
                }
            }
        }
    } }

    // The empty key is loaded from a wallet; when that is done the question that failed goes out again.
    val loadKey: @Composable (Modifier) -> Unit = { room -> Box(room) {
        val close = { loadingKey = false; if (didLoad) { didLoad = false; state.retry?.invoke() } }
        androidx.activity.compose.BackHandler { close() }
        selectedTetnic?.let { t -> LoadKeyScreen(t, "this access key", onLoaded = { didLoad = true }) { close() } }
    } }

    val choose: @Composable (Modifier) -> Unit = { room -> Box(room) {
        androidx.activity.compose.BackHandler { choosing = false }
        selectedTetnic?.let { t -> RoutesScreen(t, tetUi.tetnics, tetUi.rights[t.id]?.admin == true, ui.selectedAgent, onBack = { choosing = false }) { on, model -> tetnicsState.selectTetnic(on.id); state.selectAgent(model); choosing = false } }
    } }

    if (wide) BoxWithConstraints(Modifier.fillMaxSize()) { val list = listWidth(maxWidth); Row(Modifier.fillMaxSize()) {
        // Unfolded: the chats on the left, the open one on the right, as on the markets page.
        Column(Modifier.width(list).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Chats", color = Tet.Ink, style = Type.page, modifier = Modifier.weight(1f))
                SoftButton("New", icon = TetIcons.Plus, small = true) { state.newConversation() }
            }
            if (ui.conversations.isEmpty()) Text("Your chats stay on this phone.", color = Tet.Muted, style = Type.small)
            ui.conversations.sortedByDescending { it.createdAt }.forEach { c ->
                val here = c.id == ui.activeConversationId
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (here) Tet.CardHi else Color.Transparent)
                    .clickable { state.selectConversation(c.id) }.padding(horizontal = 12.dp, vertical = 13.dp)) {
                    Text(c.title.ifBlank { "Untitled" }, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(chatLine(c, System.currentTimeMillis()), color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // Unfolded: where this chat thinks, and where else it can, under the chats.
            if (selectedTetnic?.token?.isNotBlank() == true && ui.selectedAgent.isNotBlank()) selectedTetnic?.let { t ->
                io.vogsphere.tetnic.wallet.ui.components.Section("Where this chat thinks", Modifier.padding(top = 14.dp, bottom = 8.dp))
                RouteList(t, Runners.routedIn(ui.messages.map { it.role to it.content })) { say -> if (ui.streaming) state.queue(say) else doSend(ui.selectedAgent, say) }
            }
        }
        VerticalDivider(Modifier.padding(horizontal = 18.dp), 1.dp, Tet.Line)
        if (loadingKey) loadKey(Modifier.weight(1f).fillMaxHeight()) else if (choosing) choose(Modifier.weight(1f).fillMaxHeight()) else talk(Modifier.weight(1f).fillMaxHeight())
    } } else if (loadingKey) loadKey(Modifier.fillMaxSize()) else if (choosing) choose(Modifier.fillMaxSize()) else talk(Modifier.fillMaxSize())

    // The tetnics this chat can think on. A tap says it in the chat, as a person would write it.
    if (routing && !wide) selectedTetnic?.let { t ->
        RouteSheet(t, Runners.routedIn(ui.messages.map { it.role to it.content }), onClose = { routing = false }) { say ->
            routing = false
            if (ui.selectedAgent.isNotBlank()) { if (ui.streaming) state.queue(say) else doSend(ui.selectedAgent, say) }
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, name: String, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).padding(4.dp).clip(CircleShape).background(Tet.CardHi).border(1.dp, Tet.Line, CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, name, tint = Tet.Ink, modifier = Modifier.size(18.dp))
    }

/** Before the first word: what to do without a key, or a few questions to begin with. */
@Composable
private fun EmptyChat(noKey: Boolean, agent: String, onScan: () -> Unit, onAsk: (String) -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        GroupEmblem(Modifier.size(84.dp))
        Spacer(Modifier.height(6.dp))
        Text(if (noKey) "No access key yet" else agentName(agent).ifBlank { "No agent yet" }, color = Tet.Ink, style = Type.big, textAlign = TextAlign.Center)
        Text(when { noKey -> "The agents of this group answer people with a key. Scan the code of the tetnic and the app fetches one."
                    agent.isBlank() -> "This tetnic has not told who can answer. Tap Change to look again."
                    else -> "Ask anything. The answer comes from the group's own machines." },
             color = Tet.Muted, style = Type.small, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 340.dp))
        Spacer(Modifier.height(8.dp))
        if (noKey) MainButton("Scan a code", icon = TetIcons.Scan, onClick = onScan)
        else if (agent.isNotBlank()) STARTERS.forEach { q ->
            Row(Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Tet.Card).border(1.dp, Tet.Line, RoundedCornerShape(16.dp)).clickable { onAsk(q) }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(q, color = Tet.Ink, style = Type.small, modifier = Modifier.weight(1f))
                Icon(TetIcons.Send, null, tint = Tet.Green, modifier = Modifier.size(16.dp))
            }
        }
    }

/** What an agent is called: its own name, without the tetnic it is routed to. */
internal fun agentName(agent: String) = agent.substringBefore('@').replaceFirstChar { it.uppercase() }

private val STARTERS = listOf("What can you do for me?", "How much did I use today?", "Show me the last day as a chart")
