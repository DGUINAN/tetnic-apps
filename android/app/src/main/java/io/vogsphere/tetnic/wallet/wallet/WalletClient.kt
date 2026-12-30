package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Where the key of a wallet is. */
enum class KeptBy { Phone, Tetnic }

/** A wallet of one group. [tetnic] is the id of the [TetnicEntry] that answers for it. Amounts in the smallest unit, [WalletClient.DECIMALS] decimals. */
/** [known] is false for a wallet on this phone whose tetnic does not answer: it is there, and nobody can say now what is in it. */
data class Purse(val keptBy: KeptBy, val address: String, val name: String, val tetnic: String, val balance: Long, val sends: Long, val mine: Boolean = true, val known: Boolean = true) {
    val amount: BigDecimal get() = WalletClient.coins(balance)
}

/** One change of a wallet: the block, what came (+) or went (-), what it held then, and the other side when the block names one. */
data class WalletStep(val epoch: Long, val change: Long, val balance: Long, val others: List<String>)
data class WalletHistory(val steps: List<WalletStep>, val next: Long?, val complete: Boolean)

/** What the group made of a payment. [epoch] is the block, null when the tetnic does not know it. */
data class Paid(val epoch: Long?, val balance: Long?)

/** What a load made of an access key: the payment, what was [loaded], whether the value was added now ([fresh]) and what the key holds now ([value]). */
data class KeyLoaded(val paid: Paid, val loaded: Long, val fresh: Boolean, val value: Long, /** The key that got the value, as the tetnic names it; empty from an older tetnic. */ val key: String = "")

/** What one key may pay for with its own wallets kept by a tetnic: the wallets, and the other keys of the same account it may fill ([fills], their public ids). */
data class Payable(val wallets: List<Purse>, val fills: List<String>)

/** A wallet a key can be loaded from, and the entry whose key pays (the wallet's own key). [own]: that key is the one being loaded. */
data class LoadFrom(val purse: Purse, val payer: TetnicEntry, val own: Boolean)

/** The wallets of a tetnic (`/api/wallet/…`). Every call carries the access key of [entry]. */
class WalletClient(private val entry: TetnicEntry) {

    /** The tetnic said no, in its own words. */
    class Refused(val status: Int, message: String) : Exception(message)

    fun balance(address: String): Pair<Long, Long> = JSONObject(ask("balance?address=" + enc(address))).let { it.getLong("balance") to it.getLong("sends") }
    fun kept(): List<Purse> = parseList(ask("list"), entry.id)

    /**
     * What this client's key may pay for from its own wallets here: the wallets, and which other keys of the same account it may fill.
     * A tetnic from before this route says no; then it is the key's own wallets and no other key, as before.
     */
    fun payable(): Payable = try { parsePayable(ask("loadable"), entry.id) }
        catch (e: Refused) { if (olderTetnic(e.status)) Payable(kept().filter { it.mine }, emptyList()) else throw e }
    fun create(name: String): Purse = purse(JSONObject(ask("create", JSONObject().put("name", name.trim()))), entry.id)
    fun history(address: String, before: Long? = null): WalletHistory = parseHistory(ask("history?address=" + enc(address) + (before?.let { "&before=$it" } ?: "")))

    /** From a wallet the tetnic keeps. The same [id] never pays twice, so it may be handed in again when no answer came. */
    fun send(from: String, to: String, minor: Long, id: String): Paid =
        parsePaid(ask("send", JSONObject().put("from", from).put("to", to).put("amount", minor).put("id", id)))

    /**
     * Loads an access key from one of THIS client's own wallets kept here: its own key, or with [target] (a public id) another key
     * of the same account. The payer is always the wallet's own key. The coins go to the tetnic's cash register ("the treasury") and
     * the key gets the same value. The same [id] never pays or loads twice, so it is handed in again when no answer came.
     */
    fun load(from: String, minor: Long, id: String, target: String? = null): KeyLoaded =
        parseLoaded(ask("load", JSONObject().put("from", from).put("amount", minor).put("id", id).apply { if (target != null) put("key", target) }))

    /** A payment this phone has signed. */
    fun submit(signed: ByteArray): Paid = parsePaid(ask("submit", JSONObject().put("artifact", java.util.Base64.getEncoder().encodeToString(signed))))

    private fun ask(path: String, body: JSONObject? = null): String {
        val c = URL(entry.url.trimEnd('/') + "/api/wallet/" + path).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        // A payment is answered when the group has decided; a first look at the history reads many blocks.
        c.readTimeout = 60_000
        c.setRequestProperty("Accept", "application/json"); c.setRequestProperty("Authorization", "Bearer " + entry.token)
        try {
            if (body != null) {
                c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = c.responseCode
            if (status !in 200..299) throw Refused(status, refusal(status, c.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()))
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    companion object {
        const val DECIMALS = 9
        fun coins(minor: Long): BigDecimal = BigDecimal(minor).movePointLeft(DECIMALS)
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        fun refusal(status: Int, body: String): String = when (status) {
            401 -> "This access key is not valid on this tetnic any more."
            404 -> runCatching { JSONObject(body).getString("error") }.getOrNull()?.takeIf { it.contains("wallet") } ?: "This tetnic has no wallets yet. It needs a newer version."
            else -> runCatching { JSONObject(body).getString("error") }.getOrNull()?.takeIf { it.isNotBlank() } ?: "The tetnic could not do that."
        }.replaceFirstChar { it.uppercase() }.let { if (it.endsWith(".")) it else "$it." }

        private fun purse(o: JSONObject, tetnic: String) = Purse(KeptBy.Tetnic, o.getString("address"), o.optString("name").ifBlank { "Wallet" }, tetnic, o.getLong("balance"), o.getLong("sends"), o.optBoolean("mine", true))
        fun parseList(json: String, tetnic: String): List<Purse> = JSONObject(json).optJSONArray("wallets").let { a -> if (a == null) emptyList() else (0 until a.length()).map { purse(a.getJSONObject(it), tetnic) } }
        /** The answer of the loadable list for a bearer key: its own wallets (name, address, balance) and the keys it may fill. */
        fun parsePayable(json: String, tetnic: String): Payable = JSONObject(json).let { all ->
            val a = all.optJSONArray("wallets"); val k = all.optJSONArray("keys")
            Payable(if (a == null) emptyList() else (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optBoolean("mine", true) }.map { o ->
                Purse(KeptBy.Tetnic, o.getString("address"), o.optString("name").ifBlank { "Wallet" }, tetnic, o.getLong("balance"), o.optLong("sends", 0), true) },
                if (k == null) emptyList() else (0 until k.length()).mapNotNull { k.optJSONObject(it)?.optString("h")?.takeIf { h -> h.isNotBlank() } }) }

        /** The public id of an access key, as the tetnic makes it from the key: what names a key without giving it away. */
        fun keyHash(secret: String): String = java.security.MessageDigest.getInstance("SHA-256")
            .digest(("tetnic-access-token\n" + secret).toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

        /**
         * Every wallet the key of [target] can be loaded from, the fullest first: its own, and those of the other keys this phone
         * holds for the same tetnic, when their tetnic says they may fill it (so never on an older tetnic, which would load the
         * paying key itself). A sibling that cannot be asked right now is left out; trouble with the key itself is told.
         */
        fun loadSources(target: TetnicEntry, all: List<TetnicEntry>, ask: (TetnicEntry) -> Payable): List<LoadFrom> {
            val out = ask(target).wallets.map { LoadFrom(it, target, true) }.toMutableList()
            val id = keyHash(target.token)
            val home = target.url.trimEnd('/')
            all.filter { it.url.trimEnd('/') == home && it.keychainRoot == target.keychainRoot && it.token != target.token }.distinctBy { it.token }.forEach { e ->
                val p = try { ask(e) } catch (x: Exception) { null }
                if (p != null && id in p.fills) out += p.wallets.map { LoadFrom(it, e, false) }
            }
            return out.distinctBy { it.purse.address }.sortedByDescending { it.purse.balance }
        }
        /** A tetnic that does not know a route yet: not found, or not this method. Every other refusal is told as it is. */
        fun olderTetnic(status: Int): Boolean = status == 404 || status == 405
        fun parsePaid(json: String): Paid = JSONObject(json).let { Paid(if (it.isNull("epoch")) null else it.getLong("epoch"), if (it.isNull("balance")) null else it.getLong("balance")) }
        /** The answer to a load. One that does not say what the key holds now is no answer. */
        fun parseLoaded(json: String): KeyLoaded = JSONObject(json).let { KeyLoaded(parsePaid(json), it.getLong("loaded"), it.getBoolean("fresh"), it.getLong("value"), it.optString("key")) }
        fun parseHistory(json: String): WalletHistory {
            val o = JSONObject(json); val a = o.optJSONArray("steps")
            return WalletHistory(if (a == null) emptyList() else (0 until a.length()).map { i -> a.getJSONObject(i).let { s ->
                val w = s.optJSONArray("with")
                WalletStep(s.getLong("epoch"), s.getLong("change"), s.getLong("balance"), if (w == null) emptyList() else (0 until w.length()).map { w.getString(it) }) } },
                if (o.isNull("next")) null else o.getLong("next"), o.optBoolean("complete", true))
        }
    }
}
