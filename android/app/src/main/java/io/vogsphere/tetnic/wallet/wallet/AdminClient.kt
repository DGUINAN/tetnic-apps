package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One access key as a list shows it. [use] is its last day, where the tetnic tells it. */
data class KeyRow(val hash: String, val label: String, val owner: String, val created: Long, val revoked: Boolean, val self: Boolean,
                  val roles: List<String>, val calls: Long, val read: Long, val written: Long, val use: TokenUsage? = null,
                  val money: List<KeyBalance.Left> = emptyList(), val cover: String? = null)

/** One measuring of the machine, the tetnic and its engine. Values that were not measured are null. */
data class HealthPoint(val at: Long, val heap: Double?, val threads: Double?, val engineMs: Double?, val diskFree: Double?)

/** A line of the health page: what it is, how it is ("ok", "warning", "critical"), and what to do about it. */
data class HealthLine(val what: String, val status: String, val says: String, val advice: String = "")

data class Health(val status: String, val at: Long, val lines: List<HealthLine>, val history: List<HealthPoint>)

data class GpuCard(val name: String, val busy: Double?, val usedMb: Double?, val totalMb: Double?, val watts: Double?, val limitWatts: Double?, val celsius: Double?, val memoryCelsius: Double?)

data class Machine(val load: Double?, val processors: Int, val memoryGb: Double, val freeMemoryGb: Double, val heapGb: Double, val heapLimitGb: Double,
                   val diskGb: Double, val freeDiskGb: Double, val cards: List<GpuCard>)

data class EnginePoint(val at: Long, val requests: Double, val errors: Double, val read: Double, val written: Double, val firstWordMs: Double?, val perSecond: Double?, val readPerSecond: Double? = null)
data class EngineStats(val slotMs: Long, val requests: Long, val errors: Long, val read: Long, val written: Long, val cached: Long,
                       val firstWordMs: Double?, val firstWordSlowMs: Double?, val perSecond: Double?, val points: List<EnginePoint>,
                       val readPerSecond: Double? = null, val models: List<ModelSpeed> = emptyList())
data class ModelSpeed(val speed: Speed, val requests: Long, val read: Long, val written: Long)

data class LogLine(val at: String, val level: String, val logger: String, val message: String)
data class PhoneRow(val id: String, val name: String, val roles: String, val created: Long, val lastUsed: Long, val revoked: Boolean)
data class MemberRow(val id: String, val self: Boolean)
data class Consensus(val state: String, val epoch: Long, val required: Int, val commissioned: Int, val uptimeSeconds: Long, val members: List<MemberRow>)

/** The seconds [from]..[until] of a tetnic, one value each, and what runs right now. */
data class Live(val from: Long, val until: Long, val read: List<Double>, val written: List<Double>, val errors: List<Double>, val routesOut: List<Double>,
                val calls: Map<String, List<Double>>, val connections: Int, val running: List<LiveTurn>, val playground: List<LiveSession>)
/** [where]: "local", "proxy" (an outside service), "route" (another tetnic thinks for this one) or "from" (this one thinks for another). */
data class LiveTurn(val who: String, val model: String, val where: String, val seconds: Double, val written: Long, val perSecond: Double?)
data class LiveSession(val name: String, val model: String, val state: String, val atWork: Boolean, val lastActive: Long)

/** Where a model thinks: on this tetnic, at an outside service it is connected to, or on another tetnic. */
enum class Thinks { Here, Outside, Route, Session }
data class ModelRow(val id: String, val thinks: Thinks, val about: String)
/** A tetnic that this one knows, with the models it offers. */
data class KnownTetnic(val group: String, val name: String, val url: String, val models: List<String>, val verified: Boolean)

/** Asks a tetnic for what the pages "Access keys", "Routes" and everything under Admin show. Blocking; call it off the main thread. */
class AdminClient(private val base: String, private val token: String, private val timeoutMs: Int = 20_000) {

    fun rights(): Rights = parseRights(ask("/auth/whoami"))
    fun myKeys(): List<KeyRow> = keys(ask("/user/tokens.json"))
    /** Up to build 212 the list of keys has no names; the list of sessions has them. */
    fun allKeys(): List<KeyRow> = withNames(keys(ask("/admin/access/tokens.json")), runCatching { ask("/admin/sessions.json") }.getOrDefault("{}"))
    fun health(): Health = parseHealth(ask("/admin/health.json"))
    fun machine(): Machine = parseMachine(ask("/api/tetnic/machine"))
    fun engine(range: String): EngineStats? = parseEngine(ask("/admin/models/stats.json?range=$range"))
    /** What went on since second [after]; from build 213. */
    fun live(after: Long): Live = parseLive(ask("/admin/live.json?since=$after"))
    fun consensus(): Consensus = parseConsensus(ask("/status.json"))
    fun log(level: String, words: String, most: Int = 200): List<LogLine> =
        parseLog(ask("/admin/log?limit=$most" + (if (level.isBlank()) "" else "&level=$level") + (if (words.isBlank()) "" else "&contains=" + enc(words))))
    fun phones(): List<PhoneRow> = parsePhones(ask("/admin/phones"))
    fun models(): List<ModelRow> = parseModels(ask("/v1/models"))
    fun roles(): List<Pair<String, String>> = each(JSONObject(ask("/admin/roles.json")).optJSONArray("roles")) { it.optString("name") to it.optString("description") }
    fun known(): List<KnownTetnic> = parseKnown(ask("/admin/directory.json"))
    /** The conversations of the runners: [all] of this tetnic for an administrator, else those of this key and its owner's other keys. */
    fun conversations(all: Boolean): List<Conversation> = Runners.parseConversations(ask(if (all) "/admin/conversations.json" else "/user/api/sessions"))
    /** The tetnics a chat of this key can be routed to. */
    fun routes(): List<RouteTo> = Runners.parseRoutes(ask("/v1/routes"))
    /** A message to a conversation, by the handle its row carries. The model reads it when its next turn begins. */
    fun sendMessage(to: String, text: String) { ask("/user/api/messages/send", JSONObject().put("to", to).put("text", text).toString(), "application/json") }
    fun replyMessage(to: String, id: String, text: String) { ask("/user/api/messages/reply", JSONObject().put("to", to).put("id", id).put("text", text).toString(), "application/json") }
    fun messages(): List<QueuedMessage> = Runners.parseMessages(ask("/user/api/messages/read"))
    fun engineNow(): EngineNow = Runners.parseEngineNow(ask("/api/tetnic/engine/status"))
    fun liveNow(): LiveNow = Runners.parseLiveNow(ask("/api/admin/live/read"))
    /** Every developer key this tetnic stores or the chain knows, with what each may do. Administrators only. */
    fun devKeys(): List<DevKey> = DevKeys.parse(ask("/admin/devkey-rights"))
    /** Changes one right of one key and answers the key as it is afterwards. A group-wide right waits for the group's decision. */
    fun setDevRight(k: DevKey, r: DevRight, on: Boolean, password: String? = null): DevKey =
        DevKeys.parseOne(ask("/admin/devkey-rights", DevKeys.change(k, r, on, password).toString(), "application/json"))
    /** What the group decided, newest first. Any key of the group may read it. */
    fun decisions(most: Int = 50): List<Decision> = Decisions.parse(ask("/api/decisions?limit=$most"))
    /** The machine of this tetnic. Administrators only; a tetnic before this read answers 404. */
    fun hardware(): Hardware = Hardware.parse(ask("/api/admin/hardware/read"))
    /** What this tetnic recorded in the last [seconds], as graphs; none on an older tetnic that does not record (it answers 404). */
    fun recorded(seconds: Long): List<RecordedGraph> {
        val names = try { Recorded.names(ask("/admin/telemetry/list")) } catch (e: Refused) { if (e.status == 404) return emptyList() else throw e }
        if (names.isEmpty()) return emptyList()
        val now = System.currentTimeMillis() / 1000
        return Recorded.graphs(Recorded.series(ask("/admin/telemetry/series?names=${enc(names.joinToString(","))}&from=${now - seconds}&to=$now&points=120")))
    }
    /**
     * The recorded curves for one explicit window, asked with the key of this tetnic. `recorded(seconds)` fixes
     * `points=120` and `now` itself, and the fleet needs the opposite: the app sets `from`/`to` to whole steps and
     * asks every machine for the same window, so the strips can be stacked (T4).
     */
    fun recordedWindow(from: Long, to: Long, stepSeconds: Long, names: List<String> = emptyList()): List<ChartSeries> {
        val all = try { Recorded.names(ask("/admin/telemetry/list")) }
                  catch (e: Refused) { if (e.status == 404) return emptyList() else throw e }
        val use = if (names.isEmpty()) all else all.filter { it in names }
        if (use.isEmpty()) return emptyList()
        val points = ((to - from) / stepSeconds).coerceAtLeast(1L)
        return Recorded.series(ask("/admin/telemetry/series?names=${enc(use.joinToString(","))}&from=$from&to=$to&points=$points"))
    }

    /** The same for all members of the consensus group together; null on an older tetnic that cannot ask the others. */
    fun groupRecorded(seconds: Long): GroupRecorded? {
        val now = System.currentTimeMillis() / 1000
        return try { Recorded.group(ask("/admin/telemetry/group/series?from=${now - seconds}&to=$now&points=120")) } catch (e: Refused) { if (e.status == 404) null else throw e }
    }
    /**
     * Reads the live stream and gives [told] the text of every event, until the tetnic ends it or the connection that [open] was handed
     * is closed (the only way to end a read that waits). False when this tetnic has no such stream (it answers 404).
     */
    fun watch(open: (HttpURLConnection) -> Unit, told: (String) -> Unit): Boolean {
        val c = URL(base.trimEnd('/') + "/admin/live/stream").openConnection() as HttpURLConnection
        open(c)
        try {
            c.connectTimeout = timeoutMs; c.readTimeout = 40_000   // a comment comes every 15 s, so longer silence is a dead line
            c.setRequestProperty("Accept", "text/event-stream")
            if (token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
            val status = c.responseCode
            if (status == 404) return false
            if (status !in 200..299) throw Refused(status)
            c.inputStream.bufferedReader().useLines { lines -> lines.forEach { l -> LiveFeed.data(l)?.let(told) } }
            return true
        } finally { c.disconnect() }
    }
    fun connections(): Connections = Runners.parseConnections(ask("/api/admin/connection/list"))

    /** Looks at another tetnic's address and keeps what it offers; null when that worked, else why not. */
    fun find(address: String): String? {
        val a = address.trim().trimEnd('/')
        val o = JSONObject(ask("/admin/directory.json", JSONObject().put("action", "discover").put("endpoints", JSONArray(listOf(if (a.endsWith("/v1")) a else "$a/v1"))).toString(), "application/json"))
        val one = (o.optJSONArray("results") ?: o.optJSONArray("outcomes") ?: o.optJSONArray("endpoints"))?.optJSONObject(0)
        return if (o.optLong("discovered") > 0) null else one?.optString("note")?.ifBlank { null } ?: "Nothing answered at that address."
    }
    /** The name that people write after !route; the answer says what is wrong with one that can't be used. */
    fun rename(group: String, name: String) { ask("/admin/directory.json", JSONObject().put("action", "edit").put("groupHash", group).put("name", name.trim()).toString(), "application/json") }
    fun forget(group: String) { ask("/admin/directory.json", JSONObject().put("action", "remove").put("groupHash", group).toString(), "application/json") }
    fun revokeKey(hash: String) { ask("/admin/sessions/revoke", "h=" + enc(hash)) }
    fun revokePhone(id: String) { ask("/admin/phones/revoke", JSONObject().put("phone_id", id).toString(), "application/json") }
    fun setRole(hash: String, role: String, on: Boolean) { ask("/admin/roles/${if (on) "grant" else "revoke"}?token=${enc(hash)}&role=${enc(role)}", "") }

    fun plans(): List<KeyBalance.Plan> = KeyBalance.allPlans(ask("/admin/access/plans.json"))
    /** The ids of the plans that were given to this key and are running. */
    fun plansOf(hash: String): Set<String> = each(JSONObject(ask("/admin/access/token.json?h=" + enc(hash))).optJSONArray("subscriptions")) { it.optString("plan").takeIf { _ -> it.optBoolean("active") } }.filterNotNull().toSet()
    /** Coins of this group onto a key, in the smallest unit. There is no way back. */
    fun loadCoins(hash: String, minor: Long) { ask("/admin/access/tokens/load", "h=${enc(hash)}&amount_minor=$minor&currency=group&note=${enc("loaded in the app")}") }
    fun givePlan(hash: String, plan: String) { ask("/admin/access/tokens/subscribe", "h=${enc(hash)}&plan=${enc(plan)}") }
    fun takePlan(hash: String, plan: String) { ask("/admin/access/tokens/cancel", "h=${enc(hash)}&plan=${enc(plan)}") }
    fun savePlan(json: JSONObject) { ask("/admin/access/plans/save", json.toString(), "application/json") }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun ask(path: String, body: String? = null, type: String = "application/x-www-form-urlencoded"): String {
        val c = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = timeoutMs
        c.setRequestProperty("Accept", "application/json")
        if (token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
        try {
            if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", type); c.outputStream.use { it.write(body.toByteArray()) } }
            val status = c.responseCode
            if (status !in 200..299) throw Refused(status, runCatching { JSONObject(c.errorStream.use { it.readBytes().toString(Charsets.UTF_8) }).optString("error").ifBlank { null } }.getOrNull())
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    /** The tetnic said no; [says] is its own sentence when it gave one. */
    /** A refusal. [says] is the tetnic's sentence, cleaned by [plainSays] so a stack trace or a class name never reaches a screen. */
    class Refused(val status: Int, says: String? = null) : Exception("HTTP $status") { val says: String? = plainSays(says) }

    companion object {
        /**
         * The tetnic's refusal as one plain sentence. Keeps the first line, drops everything from the first stack frame or
         * " : ClassName" on, and says the one known case in words a person can act on.
         */
        fun plainSays(raw: String?): String? {
            if (raw.isNullOrBlank()) return raw
            var t = raw.replace("\r", "").lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return null
            Regex("""\s+at\s+[a-z][\w$]*(\.[\w$]+)+\(""").find(t)?.let { t = t.substring(0, it.range.first) }
            Regex("""\s*:\s*[A-Z][\w$]*(Exception|Error|Txn|42s|Artifact)?\s*:?\s*$""").let { r -> while (true) { val m = r.find(t) ?: break; if (m.range.first == 0) break; t = t.substring(0, m.range.first) } }
            t = t.trim().trimEnd(':', ' ')
            if (t.startsWith("wallet doesn't exist", ignoreCase = true) || t.startsWith("wallet does not exist", ignoreCase = true))
                return "This wallet has no coins on this group yet. Pay from a wallet of this group that holds coins, or receive coins into this one first."
            return t.ifBlank { null }
        }

        /** Older tetnics say only whether a key is an administrator's. */
        fun parseRights(body: String): Rights = JSONObject(body).let { o ->
            Rights(o.optBoolean("admin"), o.optJSONArray("roles")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }, o.optString("label")) }

        private fun <T> each(a: JSONArray?, f: (JSONObject) -> T): List<T> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map(f)
        private fun JSONObject.number(name: String): Double? = optDouble(name).takeIf { !it.isNaN() }

        /** A plan in the coin of this group: a price for a million tokens read and written, methods free, and some tokens a day for nothing. */
        fun newPlan(name: String, read: String, written: String, dailyTokens: Long, taken: Set<String>): JSONObject {
            val base = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(30).ifBlank { "plan" }
            val id = if (base !in taken) base else (2..999).map { "$base-$it" }.first { it !in taken }
            val o = JSONObject().put("plan", 1).put("id", id).put("name", name.trim()).put("currency", "group").put("new_tokens", false).put("ends", JSONObject.NULL).put("active", true)
                .put("use", JSONArray().put(JSONObject().put("for", "model:*").put("read", read).put("written", written)).put(JSONObject().put("for", "method:*").put("free", true)))
            if (dailyTokens > 0) o.put("included", JSONObject().put("tokens", dailyTokens).put("every", "day"))
            return o
        }

        /** Both lists of keys: one's own (with the hours of the last day) and everybody's (with roles). */
        fun keys(json: String): List<KeyRow> = each(JSONObject(json).optJSONArray("tokens")) {
            val use = if (it.has("series")) UsageJson.parse(it.toString()) else null
            val roles = it.optJSONArray("roles")
            KeyRow(it.optString("h"), it.optString("name").ifBlank { plainLabel(it.optString("label")) }, it.optString("owner"), it.optLong("createdUtc"), it.optBoolean("revoked"),
                it.optBoolean("self"), (0 until (roles?.length() ?: 0)).map { i -> roles!!.optString(i) },
                use?.calls?.sum() ?: it.optLong("calls"), use?.tokensIn?.sum() ?: it.optLong("tokens_in"), use?.tokensOut?.sum() ?: it.optLong("tokens_out"), use,
                KeyBalance.values(it), if (it.isNull("cover")) null else it.optString("cover").ifBlank { null })
        }

        fun withNames(keys: List<KeyRow>, sessions: String): List<KeyRow> {
            val names = each(JSONObject(sessions).optJSONArray("sessions")) { it.optString("h") to it.optString("name") }.toMap()
            return keys.map { k -> names[k.hash]?.takeIf { it.isNotBlank() && it != k.label }?.let { k.copy(label = it) } ?: k }
        }

        /** "granted by phone 6cf9… (approval d56f…)" says nothing to a person. */
        fun plainLabel(label: String): String = when {
            label.startsWith("granted by phone ") -> "Phone key " + label.removePrefix("granted by phone ").take(6)
            label.startsWith("own key of phone ") -> "Phone key " + label.removePrefix("own key of phone ").take(6)
            label.startsWith("phone login key ") -> "Phone " + label.removePrefix("phone login key ").take(6)
            else -> label.ifBlank { "Key without a name" }
        }

        fun parseHealth(json: String): Health {
            val o = JSONObject(json); val now = o.optJSONObject("latest") ?: JSONObject()
            val lines = mutableListOf<HealthLine>()
            now.optJSONObject("consensus")?.let { c ->
                lines += HealthLine("Group", c.optString("status"), "${c.optInt("commissioned")} members, ${c.optInt("required")} needed, ${if (c.optBoolean("online")) "online" else c.optString("state").lowercase()}", c.optString("action"))
            }
            now.optJSONObject("engine")?.let { e ->
                val ok = e.optBoolean("answered")
                lines += HealthLine("Model runner", e.optString("status"), if (ok) "answers in ${e.optLong("answeredMillis")} ms" else e.optString("problem").ifBlank { "does not answer" }, e.optString("action"))
            }
            each(now.optJSONArray("disk")) { d -> HealthLine("Disk", d.optString("status"), "${d.optInt("percentFree")} % free of ${d.optLong("totalBytes") / 1_000_000_000} GB", d.optString("action")) }.let { lines += it }
            each(now.optJSONArray("certificates")) { c -> HealthLine("Certificate", c.optString("status"), c.optString("problem").ifBlank { if (c.optBoolean("present")) "in place" else "missing" }, c.optString("action")) }.let { lines += it }
            now.optJSONObject("machine")?.let { m -> lines += HealthLine("Tetnic", m.optString("status"), "running for ${span(m.optLong("jvmUptimeMillis") / 1000)}, ${m.optInt("threads")} threads") }
            // `shipped` and `onChain` are revisions, not counts: one line for all of them, with how many are up to date.
            each(now.optJSONArray("anchorMemories")) { a -> a.optBoolean("ok") }.let { notes ->
                val good = notes.count { it }
                if (notes.isNotEmpty()) lines += HealthLine("Built-in notes", if (good == notes.size) "ok" else "warning", "$good of ${notes.size} are on the chain",
                    if (good == notes.size) "" else "A new tetnic takes them in by itself. If this stays, the tetnic's log says why they are refused.")
            }
            return Health(now.optString("status"), now.optLong("at"), lines, each(o.optJSONArray("history")) {
                HealthPoint(it.optLong("at"), it.number("heapFraction")?.times(100), it.number("threads"), it.number("engineAnsweredMs"), it.number("percentFree"))
            })
        }

        fun parseMachine(json: String): Machine {
            val o = JSONObject(json); val m = o.optJSONObject("memory") ?: JSONObject(); val d = o.optJSONObject("disk") ?: JSONObject()
            return Machine(o.optJSONObject("load_average")?.optString("1min")?.toDoubleOrNull(), o.optInt("processors"), m.optDouble("MemTotal_gb", 0.0), m.optDouble("MemAvailable_gb", 0.0),
                m.optDouble("this_tetnic_heap_gb", 0.0), m.optDouble("this_tetnic_heap_limit_gb", 0.0), d.optDouble("size_gb", 0.0), d.optDouble("free_gb", 0.0),
                each(o.optJSONArray("graphics_cards")) {
                    GpuCard(it.optString("name"), it.number("busy_percent"), it.number("memory_used_mb"), it.number("memory_mb"), it.number("power_w"), it.number("power_limit_w"), it.number("temperature_c"), it.number("memory_temperature_c"))
                })
        }

        /** Null when this tetnic does not keep the statistics. */
        fun parseEngine(json: String): EngineStats? {
            val o = JSONObject(json); if (!o.optBoolean("enabled")) return null
            val v = o.optJSONObject("overview") ?: JSONObject()
            return EngineStats(o.optLong("slot_ms"), v.optLong("requests"), v.optLong("errors"), v.optLong("prompt_tokens"), v.optLong("completion_tokens"), v.optLong("cached_tokens"),
                v.number("ttft_p50_ms"), v.number("ttft_p95_ms"), v.number("decode_tps_p50"), each(o.optJSONArray("series")) {
                    EnginePoint(it.optLong("t"), it.optDouble("requests", 0.0), it.optDouble("errors", 0.0), it.optDouble("prompt_tokens", 0.0), it.optDouble("completion_tokens", 0.0), it.number("ttft_p50_ms"), it.number("decode_tps_p50"), it.number("prefill_tps_p50"))
                }, v.number("prefill_tps_p50"), each(o.optJSONArray("models")) { m ->
                    ModelSpeed(Speed(m.optString("model"), m.number("read_per_second"), m.number("written_per_second"), m.number("first_word_ms")), m.optLong("requests"), m.optLong("prompt_tokens"), m.optLong("completion_tokens"))
                })
        }

        fun parseLive(json: String): Live {
            val o = JSONObject(json)
            fun row(x: JSONObject, k: String): List<Double> = x.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optDouble(it, 0.0) } } ?: emptyList()
            val calls = o.optJSONObject("calls") ?: JSONObject()
            return Live(o.optLong("from"), o.optLong("until"), row(o, "read"), row(o, "written"), row(o, "errors"), row(o, "routes_out"),
                calls.keys().asSequence().associateWith { row(calls, it) }, o.optInt("connections"),
                each(o.optJSONArray("running")) { LiveTurn(it.optString("who"), it.optString("model"), it.optString("where"), it.optDouble("seconds", 0.0), it.optLong("written"), it.number("per_second")) },
                each(o.optJSONArray("playground")) { LiveSession(it.optString("name"), it.optString("model"), it.optString("state"), it.optBoolean("at_work"), it.optLong("last_active")) })
        }

        fun parseConsensus(json: String): Consensus {
            val o = JSONObject(json); val c = o.optJSONObject("consensus") ?: JSONObject()
            return Consensus(o.optString("state"), o.optLong("epoch"), c.optInt("required"), c.optInt("commissioned"), o.optJSONObject("resources")?.optLong("uptimeSeconds") ?: 0,
                each(o.optJSONArray("members")) { MemberRow(it.optString("id").substringAfter(':'), it.optBoolean("self")) })
        }

        fun parseLog(json: String): List<LogLine> = each(JSONObject(json).optJSONArray("lines")) { LogLine(it.optString("at"), it.optString("level"), it.optString("logger").substringAfterLast('.'), it.optString("message")) }

        fun parsePhones(json: String): List<PhoneRow> = each(JSONObject(json).optJSONArray("phones")) {
            PhoneRow(it.optString("phone_id"), it.optString("device_name"), it.optString("roles"), it.optLong("created"), it.optLong("last_used"), it.optLong("revoked") > 0)
        }

        fun parseModels(json: String): List<ModelRow> = each(JSONObject(json).optJSONArray("data")) {
            val kind = it.optString("kind"); val id = it.optString("id")
            val at = when { kind == "ROUTE" || id.contains('@') -> Thinks.Route; kind == "LIVING" -> Thinks.Session; kind == "PROXY" || it.optString("owned_by") == "tetnic-proxy" -> Thinks.Outside; else -> Thinks.Here }
            ModelRow(id, at, it.optString("description").ifBlank { if (at == Thinks.Session) it.optString("model") else "" })
        }.filter { it.id.isNotBlank() }

        fun parseKnown(json: String): List<KnownTetnic> = each(JSONObject(json).optJSONArray("directory")) {
            KnownTetnic(it.optString("groupHash"), it.optString("name"), it.optString("completionsUrl"), each(it.optJSONArray("models")) { m -> m.optString("name") }, it.optString("verified") == "verified")
        }

        /** 55236 s = "15 h 20 min". */
        fun span(seconds: Long): String = when {
            seconds >= 86_400 -> "${seconds / 86_400} d ${seconds % 86_400 / 3600} h"
            seconds >= 3600 -> "${seconds / 3600} h ${seconds % 3600 / 60} min"
            else -> "${seconds / 60} min"
        }
    }
}

/** What a tetnic told about the rights of a key: [roles] only where it names them (from build 213). */
data class Rights(val admin: Boolean, val roles: Set<String>? = null, val label: String = "") {
    /** A page that needs a role is hidden only when the tetnic has said that the key does not have it. */
    fun may(role: String) = admin || roles == null || role in roles
}
