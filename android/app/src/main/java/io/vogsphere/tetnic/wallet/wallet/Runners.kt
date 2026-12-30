package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject

/**
 * One conversation of a runner of a tetnic: [kind] is completions, proxy, route or playground. What the tetnic does not know
 * is null here, never 0 (it leaves token counts out when they were not recorded).
 */
data class Conversation(val kind: String, val title: String, val model: String, val keyName: String, val running: Boolean,
                        val read: Long?, val written: Long?, val answers: Long?, val lastSeen: Long, val state: String,
                        /** The public handle a message is sent to; nothing for a row the tetnic gave none. */
                        val id: String = "")

/** A message to a conversation, as the queue tells it: who wrote it, and whether the model was handed it ([delivered]). */
data class QueuedMessage(val conversation: String, val id: String, val from: String, val kind: String, val text: String, val sent: Long, val delivered: Boolean,
                         /** True: written to a conversation of mine. False: written by me. Null: the tetnic does not say. */
                         val toMe: Boolean? = null)

/** The engine of a tetnic at this moment. Speeds are the middle of the last hour; null is "not told". */
data class EngineNow(val available: Boolean, val model: String, val state: String, val error: String?, val seats: Long?, val busy: Long?, val waiting: Long?,
                     val decode: Double?, val prefill: Double?, val firstWordMs: Double?) {
    /** It is there and answered when asked. */
    val up: Boolean get() = available && error == null
}

/** One measure over time as the telemetry tells it: [points] are seconds since 1970 and the sum of that bucket; a bucket with nothing is left out. */
data class Series(val name: String, val stepSeconds: Long, val points: List<Pair<Long, Double>>) {
    /** Every bucket from [fromSeconds] to [toSeconds] in milliseconds, with 0 where the tetnic told nothing: a line must not bridge a quiet day. */
    fun filled(fromSeconds: Long, toSeconds: Long): List<Pair<Long, Double?>> {
        if (stepSeconds <= 0 || toSeconds < fromSeconds) return emptyList()
        val at = points.toMap()
        return generateSequence(fromSeconds) { it + stepSeconds }.takeWhile { it <= toSeconds }.take(2000).map { it * 1000 to (at[it] ?: 0.0) }.toList()
    }
    val sum: Double get() = points.sumOf { it.second }
}

/** A counter of the tetnic: its last second and its last minute. */
data class Window(val second: Long, val minute: Long)
data class LiveNow(val read: Window, val written: Window, val cached: Window, val errors: Window, val routesOut: Window, val calls: Map<String, Long>, val connections: Long?, val turnsRunning: Long)

/** Another member of the group, as this tetnic sees the connection. [since] is as the tetnic gives it. */
/** [sent], [received]: the bytes this tetnic's connection to the member has carried, as the tetnic counts them at the socket; null when it does not say. */
data class Peer(val member: String, val state: String, val since: Long?, val endpoint: String, val sent: Long? = null, val received: Long? = null)

/** What one access key carried over the web door, by the key's fingerprint (the first 12 hex of its public id); "none" is every call without a key. */
data class Visitor(val fingerprint: String, val bytesIn: Long, val bytesOut: Long)

/** [at]: when this phone read it (ms), so that two reads give a rate. [webIn], [webOut]: all web visitors together; null when the tetnic does not count yet. */
data class Connections(val peers: List<Peer>, val web: Long?, val visitors: List<Visitor> = emptyList(), val webIn: Long? = null, val webOut: Long? = null, val at: Long = 0)

/** What this access key used on a tetnic it routed to, as that tetnic tells it. */
data class UsedThere(val calls: Long, val read: Long, val written: Long)

/** A tetnic a chat can be routed to. [models] are ids as `model@name`; `@name` is whatever it thinks with. */
data class RouteTo(val name: String, val group: String, val verified: Boolean, val models: List<String>, val used: UsedThere?, val error: String?)

/** The answers of `/user/api/sessions`, `/admin/conversations.json` and `/v1/routes`, and what a chat says about its own route. */
object Runners {
    private const val ROUTED = "This conversation now thinks on "
    private const val BACK = "This conversation thinks here again"
    private val KINDS = setOf("completions", "proxy", "route", "playground")

    private fun text(o: JSONObject, k: String): String = if (o.isNull(k)) "" else o.optString(k)
    private fun count(o: JSONObject, k: String): Long? = if (o.isNull(k)) null else o.optLong(k, -1).takeIf { it >= 0 }
    private fun <T> each(a: JSONArray?, f: (JSONObject) -> T): List<T> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map(f)

    /** The list alone, or under whatever name the tetnic gives it. */
    fun parseConversations(json: String): List<Conversation> {
        val t = json.trim()
        val rows = if (t.startsWith("[")) JSONArray(t) else JSONObject(t).let { o ->
            o.optJSONArray("conversations") ?: o.optJSONArray("sessions") ?: o.keys().asSequence().mapNotNull { o.optJSONArray(it) }.firstOrNull()
        }
        return each(rows) { o ->
            val kind = text(o, "kind").lowercase().takeIf { it in KINDS } ?: "completions"
            val model = text(o, "model")
            Conversation(kind, text(o, "name").ifBlank { model }, model, text(o, "keyName").ifBlank { text(o, "keyHash") }, o.optBoolean("running"),
                count(o, "tokensRead"), count(o, "tokensWritten"), count(o, "answers"), o.optLong("lastSeenUtc"), text(o, "state").lowercase().replace('_', ' '), text(o, "id"))
        }
    }

    /** `/user/api/messages/read`: the list alone, or under a name. */
    fun parseMessages(json: String): List<QueuedMessage> {
        val t = json.trim()
        val rows = if (t.startsWith("[")) JSONArray(t) else JSONObject(t).let { o -> o.optJSONArray("messages") ?: o.keys().asSequence().mapNotNull { o.optJSONArray(it) }.firstOrNull() }
        return each(rows) { o -> QueuedMessage(text(o, "conversationId"), text(o, "id"), text(o, "from"), text(o, "kind"), text(o, "text"), o.optLong("sentUtc"), o.optBoolean("delivered"), toMeOf(o)) }
    }

    /** isMine says it outright (true: one of my keys wrote it, so it is not to me); without it, the tetnic's words. */
    private fun toMeOf(o: JSONObject): Boolean? = if (o.has("isMine") && !o.isNull("isMine")) !o.optBoolean("isMine") else directionOf(text(o, "direction"))

    /** Which messages a choice of "All / To you / From you" shows (0, 1, 2). One whose direction is not known is shown only under All. */
    fun inDirection(all: List<QueuedMessage>, choice: Int): List<QueuedMessage> = when (choice) {
        1 -> all.filter { it.toMe == true }
        2 -> all.filter { it.toMe == false }
        else -> all
    }

    /** The direction of a message as the tetnic words it ("to you", "from you"); null for none or for words nobody knows. */
    fun directionOf(said: String): Boolean? = said.trim().lowercase().let { d -> when {
        d.startsWith("to") || d == "in" || d == "incoming" || d == "received" -> true
        d.startsWith("from") || d == "out" || d == "outgoing" || d == "sent" -> false
        else -> null
    } }

    private val OFFER = Regex("\\s*\\n\\(offer: [^\\n]*\\)\\s*$")

    /** An answer and its last line "(offer: …)", which `!yes` reads back and people need not: shown small. Nothing is changed in the message itself. */
    fun splitOffer(answer: String): Pair<String, String?> = OFFER.find(answer)?.let { answer.substring(0, it.range.first) to it.value.trim() } ?: (answer to null)

    private val APPROVAL = Regex("\\s*\\(approval\\b[^)]*\\)?\\s*$")

    /** The name of a key for one line: "Key granted by phone 6cf9… (approval cfd6…)" without its tail. */
    fun shortKeyName(name: String): String = name.replace(APPROVAL, "").trim()

    /** `/user/usage/series` and its relatives: `{"series":[{name, unit, step_seconds, points:[[seconds, value]]}]}`. */
    fun parseSeries(json: String): List<Series> = each(JSONObject(json).optJSONArray("series")) { s ->
        val p = s.optJSONArray("points")
        Series(text(s, "name"), s.optLong("step_seconds"), if (p == null) emptyList() else (0 until p.length()).mapNotNull { i -> p.optJSONArray(i)?.takeIf { it.length() >= 2 && !it.isNull(1) }?.let { it.optLong(0) to it.optDouble(1, 0.0) } })
    }

    private fun real(o: JSONObject, k: String): Double? = if (o.isNull(k)) null else o.optDouble(k).takeIf { !it.isNaN() && !it.isInfinite() }

    /** `/api/tetnic/engine/status`. */
    fun parseEngineNow(json: String): EngineNow {
        val o = JSONObject(json); val m = o.optJSONObject("model") ?: JSONObject()
        return EngineNow(o.optBoolean("available"), text(m, "name"), text(m, "state").lowercase().replace('_', ' '), text(m, "error").ifBlank { null },
            count(m, "seats"), count(m, "requests_now"), count(m, "waiting"), real(o, "rate_decode_tps_p50"), real(o, "rate_prefill_tps_p50"), real(o, "ttft_p95_ms"))
    }

    private fun window(o: JSONObject, k: String): Window = o.optJSONObject(k).let { w -> if (w == null) Window(0, 0) else Window(w.optLong("last_second"), w.optLong("last_minute")) }

    /** `/api/admin/live/read`. */
    fun parseLiveNow(json: String): LiveNow {
        val o = JSONObject(json); val c = o.optJSONObject("calls")
        val calls = if (c == null) emptyMap() else c.keys().asSequence().associateWith { c.optLong(it) }
        return LiveNow(window(o, "read"), window(o, "written"), window(o, "cached"), window(o, "errors"), window(o, "routes_out"), calls,
            (o.opt("connections") as? Number)?.toLong(), o.optJSONObject("turns")?.optLong("turns_running") ?: 0)
    }

    /** `/api/admin/connection/list`. */
    fun parseConnections(json: String, at: Long = System.currentTimeMillis()): Connections {
        val o = JSONObject(json)
        val bytes = o.optJSONObject("web")?.optJSONObject("bytes")
        val totals = bytes?.optJSONObject("totals")
        return Connections(each(o.optJSONArray("peers")) { p -> Peer(text(p, "member"), text(p, "state"), count(p, "since"), text(p, "endpoint2").ifBlank { text(p, "endpoint1") }, count(p, "bytes_sent"), count(p, "bytes_received")) },
            (o.optJSONObject("web")?.opt("connections") as? Number)?.toLong(),
            each(bytes?.optJSONArray("visitors")) { v -> Visitor(text(v, "visitor"), count(v, "bytes_in") ?: 0, count(v, "bytes_out") ?: 0) }.sortedByDescending { it.bytesIn + it.bytesOut },
            totals?.let { count(it, "bytes_in") }, totals?.let { count(it, "bytes_out") }, at)
    }

    /**
     * Bytes a second between two reads of a counter that only grows. Null when either read is missing, no time passed, or the
     * counter went back (the tetnic started again): then there is no rate to tell, and none is made up.
     */
    fun rate(now: Long?, before: Long?, ms: Long): Double? = if (now == null || before == null || ms <= 0 || now < before) null else (now - before) * 1000.0 / ms

    /** A count of bytes as people read it: 812 B, 1.4 kB, 23 MB, 1.2 GB (1000s, as network counters are told). */
    fun bytesText(n: Long): String = when {
        n < 1000 -> "$n B"
        n < 1_000_000 -> oneDecimal(n / 1e3) + " kB"
        n < 1_000_000_000 -> oneDecimal(n / 1e6) + " MB"
        else -> oneDecimal(n / 1e9) + " GB"
    }
    fun rateText(perSecond: Double): String = bytesText(Math.round(perSecond)) + "/s"
    private fun oneDecimal(v: Double): String = if (v >= 100) Math.round(v).toString() else String.format(java.util.Locale.ROOT, "%.1f", v).removeSuffix(".0")

    /** The line of a connection: what it carried in all and, when two reads are there, what it carries now. Null when nothing is counted. */
    fun carriedLine(inNow: Long?, outNow: Long?, inBefore: Long?, outBefore: Long?, ms: Long): String? {
        if (inNow == null && outNow == null) return null
        val all = listOfNotNull(inNow?.let { "in ${bytesText(it)}" }, outNow?.let { "out ${bytesText(it)}" }).joinToString(", ")
        val rin = rate(inNow, inBefore, ms); val rout = rate(outNow, outBefore, ms)
        val now = listOfNotNull(rin?.let { "in ${rateText(it)}" }, rout?.let { "out ${rateText(it)}" }).joinToString(", ")
        return if (now.isBlank()) all.replaceFirstChar { it.uppercase() } else "Now $now. In all $all"
    }

    /** The fingerprint the tetnic shows for an access key: the first 12 hex characters of the key's public id. */
    fun fingerprintOf(secret: String): String = WalletClient.keyHash(secret).take(12)

    fun parseRoutes(json: String): List<RouteTo> = each(JSONObject(json).optJSONArray("routes")) { o ->
        val models = o.optJSONArray("models")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
        val used = o.optJSONObject("used_there")?.let { UsedThere(it.optLong("calls"), it.optLong("tokens_in"), it.optLong("tokens_out")) }
        RouteTo(text(o, "name"), text(o, "group"), text(o, "verified") == "verified", models, used, text(o, "error").ifBlank { null })
    }.filter { it.name.isNotBlank() }

    /** What a person writes in the chat to think on [name], with [model] (an id as `model@name`, or nothing for its own). */
    fun routeCommand(name: String, model: String = ""): String = model.substringBefore('@').trim().let { m -> if (m.isBlank()) "!route $name" else "!route $name $m" }

    /**
     * The tetnic this conversation thinks on, or null when it thinks here. Read as the tetnic reads it: from its own answers to
     * `!route`, the last one counts. [said] is role and text of every message, in order.
     */
    fun routedIn(said: List<Pair<String, String>>): String? {
        var to: String? = null
        for (i in 0 until said.size - 1) {
            val (who, asked) = said[i]; val (then, answer) = said[i + 1]
            if (who != "user" || then != "assistant" || !asked.trim().startsWith("!route", ignoreCase = true)) continue
            if (answer.startsWith(BACK)) to = null
            else if (answer.startsWith(ROUTED)) answer.indexOf(" with ").let { w -> if (w > ROUTED.length) to = answer.substring(ROUTED.length, w) }
        }
        return to
    }
}
