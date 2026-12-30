package io.vogsphere.tetnic.wallet.wallet

import io.vogsphere.tetnic.wallet.keys.WalletVault
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.Base64

/**
 * A QR code with coins: `tetnic://gift?v=1&h=HOST:PORT&s=SCOPE&o=CODE`, and
 * for a personal gift also `k=` (32 bytes, the gift's own key) and `m=` (a few words). Whoever takes it signs one text; the group
 * checks it and pays. No account and no access key: the signature is all it needs.
 *
 * What is signed is built here and nowhere else, so a code can never bring a text of its own to be signed.
 */
object Gift
{
    /** [hosts] are https addresses of the same group. [seed] is there for a personal gift: whoever has the code has the gift. */
    class Code(val hosts: List<String>, val scope: String, val offer: String, val seed: ByteArray?, val words: String)

    /** [each] in the smallest unit. [left] is how many are left, [status] open, stopped or used up. */
    data class Offer(val each: Long, val kind: String, val left: Long, val status: String, val note: String)

    /** [state]: sent (on its way into a block), waiting (counted, not paid yet), paid, refused. */
    data class Answer(val state: String, val each: Long?)

    /** The tetnic said no, in words for the person. */
    class Refused(val status: Int, message: String) : Exception(message)

    private val HOST = Regex("[A-Za-z0-9](?:[A-Za-z0-9.-]{0,251}[A-Za-z0-9])?(?::[0-9]{1,5})?")

    fun find(text: String?): String? = Regex("tetnic://gift\\?[^\\s\"'<>]+").find(text.orEmpty())?.value

    /** The code, or null when it is none, not whole, or from a newer app. */
    fun parse(text: String): Code?
    {
        val q = find(text)?.substringAfter('?') ?: return null
        val all = q.split('&').mapNotNull { p -> val i = p.indexOf('='); if (i < 1) null else p.substring(0, i) to runCatching { URLDecoder.decode(p.substring(i + 1), "UTF-8") }.getOrElse { return null } }
        fun one(name: String): String? = all.filter { it.first == name }.let { if (it.size == 1) it[0].second else null }
        if (one("v") != "1") return null
        val hosts = all.filter { it.first == "h" }.map { it.second }
        val scope = one("s") ?: return null
        val offer = one("o") ?: return null
        if (hosts.isEmpty() || hosts.size > 5 || hosts.any { !HOST.matches(it) }) return null
        if (!scope.matches(Regex("(?:[0-9A-Fa-f]{2}){1,64}")) || offer.isBlank() || offer != offer.trim() || offer.length > 80 || binary(offer) != null) return null
        val seed = if (all.none { it.first == "k" }) null
            else runCatching { Base64.getUrlDecoder().decode(one("k")!!) }.getOrNull()?.takeIf { it.size == 32 } ?: return null
        return Code(hosts.map { "https://$it" }, scope, offer, seed, one("m").orEmpty().take(200))
    }

    // ------------------------------------------------------------------ the text and its bytes

    /** What the towel `promotions` wants in a claim, in this order. [group] is the id of the group in hex, [to] a wallet there. */
    private fun fields(group: String, offer: String, to: String, at: Long, publicKey: ByteArray): List<Pair<String, String>> = listOf(
        "kind" to "promotions/redeem", "group" to group, "offer_id" to offer, "to" to "b58:" + to.removePrefix("b58:"), "at" to at.toString(),
        "public_key" to "b64:" + Base64.getEncoder().encodeToString(publicKey))

    /** The chain reads a text that begins so as bytes (DynamicData.factory). */
    private fun binary(s: String): ByteArray? = when
    {
        s.length <= 4 -> null
        s.startsWith("b64:") -> Base64.getDecoder().decode(s.substring(4))
        s.startsWith("b58:") -> WalletSend.base58Decode(s.substring(4))
        s.startsWith("hex:") -> PqSigning.unhex(s.substring(4))
        else -> null
    }

    /** As DynamicData writes an object of texts: 0x0C, how many, then name, kind (0x0A text, 0x0D bytes) and value of each. */
    fun bytesOf(fields: List<Pair<String, String>>): ByteArray
    {
        var out = byteArrayOf(0x0C) + T42s.vlong(fields.size.toLong())
        for ((name, value) in fields)
        {
            val b = binary(value)
            out += T42s.utf(name) + (if (b != null) byteArrayOf(0x0D) + T42s.bin(b) else byteArrayOf(0x0A) + T42s.utf(value))
        }
        return out
    }

    /**
     * The signed text. [by] signs: the wallet itself for a code for everybody, the gift's own key ([keyOf]) for a personal gift, so
     * that nobody who sees it on its way can turn it to another wallet.
     */
    fun claim(by: WalletVault.WalletRef, group: String, offer: String, to: String, at: Long): String
    {
        val key = WalletSend.userKeyEnvelope(by)
        val f = fields(group, offer, to, at, key)
        val payload = f.joinToString(",", "{", "}") { (n, v) -> JSONObject.quote(n) + ":" + JSONObject.quote(v) }
        return "{\"payload\":" + payload + ",\"signature\":\"b64:" + Base64.getEncoder().encodeToString(WalletSend.signatureOver(by, bytesOf(f))) + "\"}"
    }

    /** The key inside a personal gift, made from its 32 bytes the way a wallet is made from its words. */
    fun keyOf(seed: ByteArray) = WalletVault.WalletRef(seed, 0)

    // ------------------------------------------------------------------ asking the group

    fun parseOffer(json: String): Offer = JSONObject(json).getJSONObject("offer").let {
        Offer(it.getLong("each"), it.optString("kind"), it.optLong("left"), it.optString("status"), it.optString("note")) }

    fun parseAnswer(json: String): Answer = JSONObject(json).let { Answer(it.getString("state"), if (it.has("each")) it.getLong("each") else null) }

    /** The id of the group behind [host], reckoned from its first keys and not taken from what it says about itself. */
    fun groupOf(host: String): String = Bootstrap.sha256Hex(Bootstrap.parseChainRootResponse(ask("$host/auth/chain-root.json")))

    fun offer(host: String, code: Code): Offer = parseOffer(ask("$host/user/api/gift/offer?s=${code.scope}&o=" + java.net.URLEncoder.encode(code.offer, "UTF-8")))

    /** The same signed text may be sent again and again: it counts once, and the answer says how far it is. */
    fun send(host: String, code: Code, signed: String): Answer = parseAnswer(ask("$host/user/api/gift/claim", JSONObject().put("scope", code.scope).put("claim", signed)))

    fun refusal(status: Int, body: String): String
    {
        val why = runCatching { JSONObject(body).optString("error") }.getOrNull().orEmpty()
        return when
        {
            status == 409 && why.isNotBlank() -> why.replaceFirstChar { it.uppercase() } + "."
            status == 404 && why.isNotBlank() -> "This code is not known there."
            status == 429 -> "Many people are taking this now. Try again in a minute."
            else -> "It did not work just now. Try again."
        }
    }

    private fun ask(url: String, body: JSONObject? = null): String
    {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 30_000
        c.setRequestProperty("Accept", "application/json")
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
}
