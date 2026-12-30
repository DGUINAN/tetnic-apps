package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One memory as a list shows it. [shared]: everyone of the group reads it; otherwise it belongs to this access key (null: not said). */
data class MemoryLine(val id: String, val title: String, val begins: String, val shared: Boolean?, val author: String, val written: String, val important: Double? = null, val reason: String = "")

/** One piece of work that an agent or a person kept memories for. */
data class MemorySession(val id: String, val active: String, val memories: Int, val summary: String)

/** A whole memory, as it is read. */
data class MemoryText(val id: String, val title: String, val body: String, val mime: String, val author: String, val written: String = "", val from: List<MemoryLink> = emptyList(), val titles: Map<String, String>? = null)

/** Another memory that links to the one being read. */
data class MemoryLink(val id: String, val author: String, val kind: String, val title: String = "")

/** A memory where reading begins, as the group has tagged it ("import", "wake-up"). */
data class MemoryStart(val id: String, val name: String, val tag: String)

/** Reads the memories that an access key may see (`/memory/…`). It only reads: nothing here writes or marks. */
class MemoryClient(private val base: String, private val token: String) {

    /** [scope]: "own" = this key and the shared ones, "token" = only this key, "common" = only the shared ones. */
    fun search(words: String, scope: String, most: Int = 30): List<MemoryLine> =
        parseFound(ask("/memory/search?q=${enc(words)}&scope=$scope&limit=$most"))

    /**
     * The newest memories this key may read, newest first, in the scopes of [search]. Null from a tetnic that does not have this
     * list yet (it answers "no such memory" there); every other refusal is told.
     */
    fun recent(scope: String = "own", most: Int = 30): List<MemoryLine>? =
        try { parseRecent(ask("/memory/recent?scope=$scope&limit=$most")) } catch (e: Refused) { if (e.status == 404) null else throw e }

    fun important(most: Int = 30): List<MemoryLine> = parseImportant(ask("/memory/important?limit=$most"))
    fun sessions(most: Int = 30): List<MemorySession> = parseSessions(ask("/memory/sessions?limit=$most"))
    fun session(id: String): List<MemoryLine> = parseSession(ask("/memory/sessions/${enc(id)}?limit=100"))
    fun read(id: String): MemoryText = parseText(ask("/memory/${enc(id)}?view=full"))
    fun starts(): List<MemoryStart> = parseStarts(ask("/memory/anchors"))

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun ask(path: String): String {
        val c = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        c.setRequestProperty("Accept", "application/json")
        if (token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
        try {
            val status = c.responseCode
            if (status !in 200..299) throw Refused(status)
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    class Refused(val status: Int) : Exception("HTTP $status")

    companion object {
        private fun <T> each(a: JSONArray?, f: (JSONObject) -> T): List<T> = if (a == null) emptyList() else (0 until a.length()).map { f(a.getJSONObject(it)) }

        fun parseFound(json: String): List<MemoryLine> = each(JSONObject(json).optJSONArray("results")) {
            val (title, rest) = headline(it.optString("snippet"))
            MemoryLine(it.getString("id"), title, rest, it.optString("space") == "common", it.optString("author"), instant(it.optLong("createdUtc")))
        }

        fun parseRecent(json: String): List<MemoryLine> = each(JSONObject(json).optJSONArray("recent")) {
            val (title, rest) = headline(it.optString("snippet"))
            MemoryLine(it.getString("id"), title, rest, it.optString("space") == "common", it.optString("author"), instant(it.optLong("createdUtc")))
        }

        /** The tags the starting pages carry, in the order they first come; and the pages of one tag (null or unknown: all of them). */
        fun tagsOf(starts: List<MemoryStart>): List<String> = starts.map { it.tag }.filter { it.isNotBlank() }.distinct()
        fun startsOf(starts: List<MemoryStart>, tag: String?): List<MemoryStart> = if (tag == null || tag !in tagsOf(starts)) starts else starts.filter { it.tag == tag }

        fun parseImportant(json: String): List<MemoryLine> = each(JSONObject(json).optJSONArray("important")) {
            val (title, rest) = headline(it.optString("begins"))
            MemoryLine(it.getString("id"), title, rest, null, "", it.optString("written"), it.optDouble("probability").takeIf { p -> !p.isNaN() }, it.optString("reason"))
        }

        fun parseSessions(json: String): List<MemorySession> = each(JSONObject(json).optJSONArray("sessions")) {
            MemorySession(it.getString("session"), it.optString("active"), it.optInt("memories"), it.optString("summary"))
        }

        fun parseSession(json: String): List<MemoryLine> = each(JSONObject(json).optJSONArray("list")) {
            val (title, rest) = headline(it.optString("begins"))
            MemoryLine(it.getString("id"), title, rest, null, "", it.optString("written"), it.optDouble("important").takeIf { p -> !p.isNaN() })
        }

        fun parseText(json: String): MemoryText {
            val o = JSONObject(json); val body = o.optString("body")
            return MemoryText(o.getString("id"), headline(body).first, withoutTitle(body), o.optString("mime"), o.optString("author"), instant(o.optLong("createdUtc")),
                each(o.optJSONArray("backlinks")) { MemoryLink(it.optString("id"), it.optString("author"), it.optString("kind"), it.optString("title")) }.distinctBy { it.id },
                o.optJSONObject("titles")?.let { t -> t.keys().asSequence().associateWith { t.optString(it) } })
        }

        fun parseStarts(json: String): List<MemoryStart> = each(JSONObject(json).optJSONArray("anchors")) { MemoryStart(it.optString("id"), it.optString("name"), it.optString("tag")) }

        private fun instant(ms: Long) = if (ms <= 0) "" else java.time.Instant.ofEpochMilli(ms).toString()

        private val head = Regex("^\\s*---\\s+(.*?)\\s+---(\\s+|$)", RegexOption.DOT_MATCHES_ALL)
        private val titled = Regex("(?:^|\\s)title:\\s*(.+?)(?=\\s+---|\\s+[a-z_]+:\\s|\\n|$)")

        /** What is left to read below the title: without the file it came from and without a heading that says the title again. */
        fun withoutTitle(text: String): String {
            val rest = withoutHead(text).replaceFirst(Regex("^file://\\S+\\s*"), "")
            return if (headline(text).first.isNotBlank() && rest.startsWith("# ")) rest.substringAfter('\n', "").trimStart() else rest
        }

        /** The text without the "--- title: … ---" block that many memories begin with. */
        fun withoutHead(text: String): String = text.replaceFirst(head, "").trimStart()

        /** A title and what follows. The title is the one in the head block or the first heading; a text without either has none (""). */
        fun headline(text: String): Pair<String, String> {
            val rest = withoutHead(text)
            val named = titled.find(text.take(600))?.groupValues?.get(1)?.trim()?.trim('"')
            val heading = if (rest.startsWith("#") && rest.contains('\n')) rest.lineSequence().first().trimStart('#').trim() else null
            val title = (named ?: heading ?: "").take(120)
            val plain = (if (heading != null) rest.substringAfter('\n') else if (named != null && rest == text) text.substringAfterLast("--- ") else rest)
            return title to plain.replace(Regex("^\\s*file://\\S+"), "").replace(Regex("[#*`>]+"), "").replace(Regex("\\s+"), " ").trim()
        }
    }
}
