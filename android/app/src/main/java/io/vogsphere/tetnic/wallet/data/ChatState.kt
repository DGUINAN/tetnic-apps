package io.vogsphere.tetnic.wallet.data

import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import io.vogsphere.tetnic.wallet.wallet.ChartSpec
import org.json.JSONArray
import org.json.JSONObject

/**
 * A single chat message. [charts] and [drewBy] carry a chart the app drew itself for the chat
 * (mobile-app design §1, `app_show_chart`): the message that drew them is the assistant turn they belong
 * to, and [drewBy] is the agent that drew them, for the card's "drawn by" frame. Both are optional — old
 * stored conversations have neither and load as plain messages.
 */
data class ChatMessage(
    val role: String,
    val content: String,
    val charts: List<ChartSpec> = emptyList(),
    val drewBy: String = "",
)

/** A conversation: a thread of messages with a title and timestamp. */
data class Conversation(
    val id: String,
    val title: String,
    val model: String,
    val createdAt: Long,
    val messages: List<ChatMessage>,
)

/** The line under a chat's title: who answers there, and when it began (today the time, then "yesterday", then the day). */
fun chatLine(c: Conversation, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    val at = java.time.Instant.ofEpochMilli(c.createdAt).atZone(zone)
    val days = java.time.temporal.ChronoUnit.DAYS.between(at.toLocalDate(), java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate())
    fun f(p: String) = java.time.format.DateTimeFormatter.ofPattern(p, java.util.Locale.US).format(at)
    val whenLine = if (c.createdAt <= 0) "" else if (days == 0L) f("HH:mm") else if (days == 1L) "yesterday, " + f("HH:mm") else f("d MMM")
    return listOf(c.model.replaceFirstChar { it.uppercase() }, whenLine).filter { it.isNotBlank() }.joinToString(" · ")
}

/** The chats with chat [id] changed; a chat that is not there yet begins now. Its title is the first question. */
fun changeChat(all: List<Conversation>, id: String, model: String, now: Long, setModel: Boolean, change: (List<ChatMessage>) -> List<ChatMessage>): List<Conversation> {
    val old = all.firstOrNull { it.id == id }
    val messages = change(old?.messages ?: emptyList())
    val title = messages.firstOrNull { it.role == "user" }?.content?.take(60) ?: "New conversation"
    val new = Conversation(id, title, if (old == null || setModel) model else old.model, old?.createdAt ?: now, messages)
    return if (old == null) all + new else all.map { if (it.id == id) new else it }
}

private fun changeLast(all: List<ChatMessage>, change: (ChatMessage) -> ChatMessage): List<ChatMessage> = if (all.isEmpty()) all else all.dropLast(1) + change(all.last())

/** The agent chosen before, if this tetnic has it, or its first one. Empty while the list is being read. */
fun agentToUse(chosen: String, agents: List<String>): String = if (chosen in agents || agents.isEmpty()) chosen else agents.first()

/**
 * The chat screen's state: selected agent, conversations, messages. Tetnic selection moved to the
 * app-wide [TetnicsState] (Claude, #3, 2026-12-15) so the top bar, the Tetnics screen and ChatScreen
 * share one selection — not a copy. Conversations are stored locally in SharedPreferences (the member
 * is stateless).
 */
class ChatState(app: android.app.Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("chat", Context.MODE_PRIVATE)

    data class Ui(
        val selectedAgent: String = "",
        val agents: List<String> = emptyList(),
        val conversations: List<Conversation> = emptyList(),
        val activeConversationId: String? = null,
        val messages: List<ChatMessage> = emptyList(),
        val streaming: Boolean = false,
        val error: String? = null,
        // M-33 (Claude, 2026-12-16, H): the raw failure detail, kept out of the chat by default and
        // shown only behind a tap — the chat never shows raw JSON on its own.
        val errorDetail: String? = null,
        /** When the question now being answered was sent. */
        val askedAt: Long = 0,
        /** Written while an answer was still coming, by chat; goes out when that answer is finished. */
        val queued: Map<String, String> = emptyMap(),
    ) { val waiting: String? get() = queued[activeConversationId] }

    /** The answer being fetched. It lives here and not on the page, so that another page or another chat does not cut it off. */
    var answering: kotlinx.coroutines.Job? = null
    /** What "Try again" does. */
    var retry: (() -> Unit)? = null

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    init { refresh() }

    fun refresh() {
        val conversations = loadConversations()
        _ui.update {
            it.copy(
                conversations = conversations,
                activeConversationId = it.activeConversationId ?: conversations.maxByOrNull { c -> c.createdAt }?.id,
            )
        }
        // Load messages for the active conversation
        val activeId = _ui.value.activeConversationId
        if (activeId != null) {
            val conv = conversations.firstOrNull { it.id == activeId }
            if (conv != null) _ui.update { it.copy(messages = conv.messages, selectedAgent = conv.model) }
        }
    }

    fun setAgents(agents: List<String>) {
        _ui.update { it.copy(agents = agents, selectedAgent = agentToUse(it.selectedAgent, agents)) }
    }

    fun selectAgent(agent: String) {
        _ui.update { it.copy(selectedAgent = agent) }
    }

    fun selectConversation(id: String) {
        val conv = _ui.value.conversations.firstOrNull { it.id == id } ?: return
        // A chat with an agent of another tetnic is continued with one that is here.
        _ui.update { it.copy(activeConversationId = id, messages = conv.messages, selectedAgent = if (conv.model in it.agents) conv.model else agentToUse(it.selectedAgent, it.agents)) }
    }

    fun newConversation() {
        val id = "conv-${System.currentTimeMillis()}"
        _ui.update { it.copy(activeConversationId = id, messages = emptyList()) }
    }

    /** Adds a message to the open chat and says which chat that is. */
    fun addMessage(role: String, content: String): String {
        if (_ui.value.activeConversationId == null) newConversation()   // the first chat on this phone is kept too
        val id = _ui.value.activeConversationId!!
        edit(id, _ui.value.selectedAgent) { it + ChatMessage(role, content) }
        return id
    }

    /** More of the answer in chat [id]; written to the phone at most once a second, and at the end by [keep]. */
    fun appendToLast(id: String, more: String) = edit(id, save = System.currentTimeMillis() - savedAt > 1_000) { changeLast(it) { m -> m.copy(content = m.content + more) } }

    /** Takes the last message of chat [id] off, e.g. the empty answer of a question that failed. */
    fun removeLastMessage(id: String) = edit(id) { it.dropLast(1) }

    /** Puts charts the app drew into the answer they belong to, and says which agent drew them. */
    fun appendChartsToLast(id: String, charts: List<ChartSpec>, drewBy: String) = edit(id) { changeLast(it) { m -> m.copy(charts = m.charts + charts, drewBy = drewBy) } }

    fun messagesOf(id: String): List<ChatMessage> = _ui.value.conversations.firstOrNull { it.id == id }?.messages ?: emptyList()

    private fun edit(id: String, model: String? = null, save: Boolean = true, change: (List<ChatMessage>) -> List<ChatMessage>) {
        _ui.update { u ->
            val all = changeChat(u.conversations, id, model ?: u.selectedAgent, System.currentTimeMillis(), model != null, change)
            u.copy(conversations = all, messages = if (u.activeConversationId == id) all.first { it.id == id }.messages else u.messages)
        }
        if (save) keep()
    }

    fun queue(text: String) {
        val id = _ui.value.activeConversationId ?: return
        _ui.update { it.copy(queued = it.queued + (id to listOfNotNull(it.queued[id], text).joinToString("\n"))) }
    }

    fun takeQueued(): String { val t = _ui.value.waiting ?: ""; _ui.update { it.copy(queued = it.queued - (it.activeConversationId ?: "")) }; return t }

    fun setAsked(at: Long) = _ui.update { it.copy(askedAt = at) }

    fun setStreaming(streaming: Boolean) {
        val app = getApplication<android.app.Application>()
        if (streaming) io.vogsphere.tetnic.wallet.AnswerService.begin(app, _ui.value.selectedAgent.replaceFirstChar { it.uppercase() })
        else io.vogsphere.tetnic.wallet.AnswerService.end(app)
        _ui.update { it.copy(streaming = streaming) }
    }

    fun setError(error: String?, detail: String? = null) {
        _ui.update { it.copy(error = error, errorDetail = detail) }
    }

    private fun loadConversations(): List<Conversation> {
        val raw = prefs.getString("conversations", null) ?: return emptyList()
        val a = JSONArray(raw)
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val msgs = mutableListOf<ChatMessage>()
            val msgArr = o.optJSONArray("messages")
            if (msgArr != null) {
                for (j in 0 until msgArr.length()) {
                    val m = msgArr.getJSONObject(j)
                    val charts = mutableListOf<ChartSpec>()
                    val chartsArr = m.optJSONArray("charts")
                    if (chartsArr != null) {
                        for (k in 0 until chartsArr.length()) {
                            chartsArr.optJSONObject(k)?.let { c -> ChartSpec.fromJson(c)?.let { charts.add(it) } }
                        }
                    }
                    msgs.add(ChatMessage(
                        m.getString("role"),
                        m.getString("content"),
                        charts,
                        m.optString("drewBy", ""),
                    ))
                }
            }
            Conversation(
                id = o.getString("id"),
                title = o.optString("title", ""),
                model = o.optString("model", ""),
                createdAt = o.optLong("createdAt", 0),
                messages = msgs,
            )
        }
    }

    private var savedAt = 0L

    /** Writes the chats to the phone. */
    fun keep() {
        savedAt = System.currentTimeMillis()
        val conversations = _ui.value.conversations
        val a = JSONArray()
        conversations.forEach { c ->
            val msgArr = JSONArray()
            c.messages.forEach { m ->
                val mo = JSONObject().put("role", m.role).put("content", m.content)
                if (m.charts.isNotEmpty()) {
                    val arr = JSONArray()
                    m.charts.forEach { arr.put(it.toJson()) }
                    mo.put("charts", arr)
                }
                if (m.drewBy.isNotEmpty()) mo.put("drewBy", m.drewBy)
                msgArr.put(mo)
            }
            a.put(JSONObject()
                .put("id", c.id)
                .put("title", c.title)
                .put("model", c.model)
                .put("createdAt", c.createdAt)
                .put("messages", msgArr))
        }
        prefs.edit().putString("conversations", a.toString()).apply()
    }
}