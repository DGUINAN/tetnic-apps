package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Somebody in a room. [by] tells two with the same name apart; [address] is where they receive coins, if they show one. */
data class RoomMember(val name: String, val by: String, val me: Boolean, val here: Boolean, val address: String?,
                      val kind: String = "key", val model: String = "", val addedBy: String = "", val pays: Boolean = false) {
    /** A model that a member added to the room. It answers when a message names it with @; who added it pays. */
    val isModel: Boolean get() = kind == "model"
}

/** A model the tetnic offers for a room. [where]: here (its own engine), outside (a service), or a route. */
data class OfferedModel(val id: String, val where: String, val about: String = "")

/**
 * A message of a room. Kinds: message, request (somebody asks for [amount]), payment (coins were sent: [amount] and [state] are
 * written by the tetnic from the real payment, never by the sender). Amounts in the smallest unit.
 */
data class RoomMessage(val n: Long, val id: String, val from: String, val by: String, val mine: Boolean, val kind: String, val text: String, val at: Long,
                       val amount: Long? = null, val state: String = "", val block: Long? = null, val request: Long? = null, val paid: Boolean = false,
                       val model: Boolean = false)

/** A room where people talk on one tetnic. [invite] is there while the room waits for somebody to join with it. */
data class Room(val id: String, val name: String, val members: List<RoomMember>, val count: Long, val invite: String?, val last: RoomMessage?,
                val messages: List<RoomMessage> = emptyList(), val next: Long = 0, val writing: List<String> = emptyList()) {
    val me: RoomMember? get() = members.firstOrNull { it.me && it.here }
    val others: List<RoomMember> get() = members.filter { !it.me && it.here }
    /** The other people, without the models. */
    val people: List<RoomMember> get() = others.filter { !it.isModel }
    val models: List<RoomMember> get() = others.filter { it.isModel }
}

object PeopleChat {
    private fun JSONObject.text(k: String) = if (isNull(k)) "" else optString(k)
    private fun JSONObject.long(k: String): Long? = if (isNull(k) || !has(k)) null else optLong(k)

    fun message(o: JSONObject) = RoomMessage(o.optLong("n"), o.text("id"), o.text("from"), o.text("by"), o.optBoolean("mine"), o.text("kind").ifBlank { "message" }, o.text("text"), o.optLong("at"),
        o.long("amount"), o.text("state"), o.long("block"), o.long("request"), o.optBoolean("paid"), o.optBoolean("model"))

    fun room(o: JSONObject): Room {
        fun <T> each(k: String, f: (JSONObject) -> T): List<T> = o.optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map(f) }.orEmpty()
        return Room(o.text("room"), o.text("name"), each("members") { RoomMember(it.text("name"), it.text("by"), it.optBoolean("me"), it.optBoolean("here", true), it.text("address").ifBlank { null },
                it.text("kind").ifBlank { "key" }, it.text("model"), it.text("added_by"), it.optBoolean("pays")) },
            o.optLong("count"), o.text("invite").ifBlank { null }, o.optJSONObject("last")?.let(::message), each("messages", ::message), o.optLong("next"),
            o.optJSONArray("writing")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty())
    }
    fun parseModels(json: String): List<OfferedModel> = JSONObject(json).optJSONArray("models")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { OfferedModel(it.text("id"), it.text("where"), it.text("about")) } }.orEmpty()

    /** Who of the models is writing now, as a line; blank when none. */
    fun writingLine(r: Room?): String = r?.writing.orEmpty().let { w -> when (w.size) { 0 -> ""; 1 -> "${w[0]} is writing…"; else -> w.dropLast(1).joinToString(", ") + " and ${w.last()} are writing…" } }

    /** Where a model thinks, in a word or two. */
    fun whereWords(m: OfferedModel): String = when (m.where) {
        "here", "tetnic" -> "on this tetnic"
        "outside", "tetnic-proxy" -> "an outside service"
        "route", "tetnic-route" -> m.about.ifBlank { "on another tetnic" }
        else -> m.where
    }

    /** The name somebody gets in a room when they wrote none: their own name in the app, or else the key's label without its device. */
    fun nameFor(written: String, myName: String, label: String): String =
        written.trim().ifBlank { myName.trim() }.ifBlank { label.substringBefore(" on ").trim() }.take(40)

    /** A tetnic in a few characters: the first part of its name, or number and port when it has no name. */
    fun tetnicWord(url: String): String = runCatching { java.net.URI(url.trim()) }.getOrNull()?.let { u ->
        val h = u.host.orEmpty()
        if (h.isEmpty()) "" else if (h.all { it.isDigit() || it == '.' } || h == "localhost") h + (if (u.port > 0) ":${u.port}" else "") else h.substringBefore('.')
    }.orEmpty()
    fun parseRoom(json: String): Room = room(JSONObject(json))
    fun parseRooms(json: String): List<Room> = JSONObject(json).optJSONArray("rooms")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map(::room) }.orEmpty()
    fun parseMessage(json: String): RoomMessage = message(JSONObject(json))
    /** Whether the key may START conversations; null from a tetnic older than the role. */
    fun parseMayStart(json: String): Boolean? = JSONObject(json).let { if (it.has("may_start")) it.optBoolean("may_start") else null }

    /** What a room is called in the list: its own name, or else who is in it beside oneself. */
    fun title(r: Room): String = r.name.ifBlank { r.others.joinToString(", ") { it.name }.ifBlank { if (r.invite != null) "Waiting for somebody to join" else "Only you" } }

    /** The line under a room in the list. */
    fun lastLine(r: Room): String = r.last?.let { m -> (if (m.mine) "You: " else "") + oneLine(m) } ?: if (r.invite != null) "Send the invite to the other" else "Nothing said yet"

    fun oneLine(m: RoomMessage): String = when (m.kind) {
        "payment" -> "sent ${coins(m.amount)} coins"
        "request" -> "asks for ${coins(m.amount)} coins"
        else -> m.text.replace('\n', ' ')
    }

    fun coins(minor: Long?): String = if (minor == null) "?" else WalletClient.coins(minor).stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()

    /** How a payment stands, in a few words. */
    fun stateWords(m: RoomMessage): String = when (m.state) {
        "paid" -> if (m.block != null) "in block ${m.block}" else "arrived"
        "never" -> "was never made"
        "sent" -> "sent, the group has not answered yet"
        else -> m.state
    }

    /** The invite as a link, for a message or a code to scan. */
    fun inviteLink(code: String): String = "tetnic:chat/$code"

    /** The invite in what somebody pasted or scanned: the link, or the bare code with or without spaces and dashes. Null: none. */
    fun inviteOf(text: String): String? {
        val t = text.trim().substringAfter("tetnic:chat/", text.trim()).substringBefore('?').uppercase().filter { it.isLetterOrDigit() }
        return t.takeIf { it.length == 12 && it.all { c -> c in "ABCDEFGHJKMNPQRSTUVWXYZ23456789" } }
    }

    /** The messages one has, with those that just came: by number, oldest first; a newer copy of a message replaces the older. */
    fun merge(had: List<RoomMessage>, came: List<RoomMessage>): List<RoomMessage> = (had.associateBy { it.n } + came.associateBy { it.n }).values.sortedBy { it.n }

    /**
     * From where to read on: after the newest one has. Among the last [RECENT], a payment that is only "sent" and a request that
     * is not paid are read again, to see how they ended.
     */
    fun since(had: List<RoomMessage>): Long =
        (had.takeLast(RECENT).firstOrNull { (it.kind == "payment" && it.state == "sent") || (it.kind == "request" && !it.paid) }?.n?.minus(1)) ?: (had.lastOrNull()?.n ?: 0)
    const val RECENT = 50

    /** An id of one's own for a message or a payment: the same one is handed in again when no answer came. */
    fun newId(): String = "app-" + java.util.UUID.randomUUID().toString()
}

/** The rooms of one access key on its tetnic (`/api/tetnic/chat/`). */
class PeopleClient(private val entry: TetnicEntry, private val timeoutMs: Int = 20_000) {
    fun rooms(): List<Room> = PeopleChat.parseRooms(ask("rooms"))
    /** The rooms, and whether this key may start a conversation (null: the tetnic does not say). */
    fun roomsAndMay(): Pair<List<Room>, Boolean?> = ask("rooms").let { PeopleChat.parseRooms(it) to PeopleChat.parseMayStart(it) }
    fun open(asName: String): Room = PeopleChat.parseRoom(ask("open", JSONObject().put("as", asName)))
    fun join(invite: String, asName: String): Room = PeopleChat.parseRoom(ask("join", JSONObject().put("invite", invite).put("as", asName)))
    fun invite(room: String): Room = PeopleChat.parseRoom(ask("invite", JSONObject().put("room", room)))
    fun read(room: String, since: Long): Room = PeopleChat.parseRoom(ask("read?room=${enc(room)}&since=$since"))
    fun send(room: String, id: String, text: String): RoomMessage = PeopleChat.parseMessage(ask("send", JSONObject().put("room", room).put("id", id).put("text", text)))
    fun request(room: String, id: String, minor: Long, text: String): RoomMessage =
        PeopleChat.parseMessage(ask("send", JSONObject().put("room", room).put("id", id).put("kind", "request").put("amount", minor).put("text", text)))
    /** Where one receives coins, shown to the room; null shows none. */
    fun show(room: String, address: String?): Room = PeopleChat.parseRoom(ask("address", JSONObject().put("room", room).put("address", address ?: "")))
    /** Pays the other from a wallet this tetnic keeps for this key. The same [id] never pays twice. */
    fun pay(room: String, from: String, minor: Long, id: String, to: String? = null): RoomMessage =
        PeopleChat.parseMessage(ask("pay", JSONObject().put("room", room).put("from", from).put("amount", minor).put("id", id).apply { if (to != null) put("to", to) }))
    /** Pays a request: whom and how much is what the request says. */
    fun payRequest(room: String, from: String, request: Long, id: String): RoomMessage = PeopleChat.parseMessage(ask("pay", JSONObject().put("room", room).put("from", from).put("request", request).put("id", id)))
    /** One's own name in the room. */
    fun rename(room: String, name: String): Room = PeopleChat.parseRoom(ask("name", JSONObject().put("room", room).put("as", name)))
    /** The models this tetnic offers for a room. */
    fun models(): List<OfferedModel> = PeopleChat.parseModels(ask("models"))
    /** Adds a model to the room. Its turns are paid from this key. */
    fun addModel(room: String, model: String): Room = PeopleChat.parseRoom(ask("model", JSONObject().put("room", room).put("model", model)))
    fun removeModel(room: String, by: String): Room = PeopleChat.parseRoom(ask("model", JSONObject().put("room", room).put("remove", by)))
    fun leave(room: String) { ask("leave", JSONObject().put("room", room)) }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun ask(path: String, body: JSONObject? = null): String {
        val c = URL(entry.url.trimEnd('/') + "/api/tetnic/chat/" + path).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = timeoutMs
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("Authorization", "Bearer ${entry.token}")
        try {
            if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toString().toByteArray()) } }
            val status = c.responseCode
            if (status !in 200..299) throw AdminClient.Refused(status, runCatching { JSONObject(c.errorStream.use { it.readBytes().toString(Charsets.UTF_8) }).optString("error").ifBlank { null } }.getOrNull())
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    companion object {
        /** A refusal in plain words: the tetnic's own sentence, or what the number means for a chat. */
        fun plain(e: Exception): String {
            val r = e as? AdminClient.Refused ?: return "This tetnic cannot be reached."
            return r.says?.trim()?.takeIf { it.isNotEmpty() }?.replaceFirstChar { it.uppercase() }?.let { if (it.endsWith(".")) it else "$it." } ?: when (r.status) {
                401 -> "This access key is not valid on this tetnic any more."
                404 -> "This tetnic has no chat between people yet."
                else -> "This tetnic could not do that."
            }
        }
        /** Whether an id may be handed in again after this failure: when no answer came, or the group has not decided. A clear no ends it. */
        fun keepsId(e: Exception): Boolean = (e as? AdminClient.Refused)?.status?.let { it >= 500 } ?: true
    }
}
