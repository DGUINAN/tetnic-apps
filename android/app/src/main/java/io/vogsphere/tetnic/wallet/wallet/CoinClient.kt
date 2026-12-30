package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL

/*
 * Bitcoin and Ether wallets an access key has on its tetnic. The tetnic keeps the key and signs; during the trial one send moves at most what the tetnic
 * says (100 USD by default: "Limit not ban").
 */

/** Bitcoin or Ether: how the tetnic names its amounts. */
enum class Coin(val code: String, val path: String, val title: String, val digits: Int, val decimals: Int, val hint: String) {
    BTC("BTC", "btc", "Bitcoin", 8, 8, "To: a Bitcoin address (bc1…, 1…, 3…)"),
    ETH("ETH", "eth", "Ether", 6, 18, "To: an Ether address (0x…)");

    fun units(minor: String): BigDecimal = (minor.toBigDecimalOrNull() ?: BigDecimal.ZERO).movePointLeft(decimals).stripTrailingZeros()
    /** "0.0005" → the smallest units as text (sats or wei); null when it is not an amount. */
    fun minor(text: String): String? = text.trim().replace(",", "").toBigDecimalOrNull()?.let { v ->
        if (v.signum() <= 0) null else runCatching { v.movePointRight(decimals).toBigIntegerExact().toString() }.getOrNull() }
    fun qr(address: String) = if (this == BTC) "bitcoin:$address" else "ethereum:$address"
}

data class CoinPurse(val coin: Coin, val address: String, val name: String, val tetnic: String, val amount: BigDecimal, val pending: BigDecimal, val trouble: String? = null)

/** The trial's rule as the tetnic tells it, in its own words. */
data class CoinTrial(val why: String?, val maySend: Boolean)
data class CoinWallets(val coin: Coin, val on: Boolean, val network: String, val trial: CoinTrial?, val wallets: List<CoinPurse>)
data class CoinSent(val id: String, val amount: BigDecimal, val fee: BigDecimal?, val already: Boolean, val note: String?, val link: String?)

class CoinClient(private val entry: TetnicEntry, private val coin: Coin) {

    fun list(): CoinWallets = parseList(coin, ask("list"), entry.id)
    fun create(name: String): String = JSONObject(ask("create", JSONObject().put("name", name.trim()))).getString("address")

    /** [minor] null = everything. The same [id] is never sent twice, so it may be handed in again when no answer came. */
    fun send(from: String, to: String, minor: String?, speed: String, id: String): CoinSent = parseSent(coin, ask("send", JSONObject()
        .put("from", from).put("to", to.trim()).put(if (coin == Coin.BTC) "amount_sats" else "amount_wei", minor ?: "all").put("speed", speed).put("id", id)))


    private fun ask(path: String, body: JSONObject? = null): String {
        val c = URL(entry.url.trimEnd('/') + "/api/wallet/" + coin.path + "/" + path).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 60_000
        c.setRequestProperty("Accept", "application/json"); c.setRequestProperty("Authorization", "Bearer " + entry.token)
        try {
            if (body != null) {
                c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = c.responseCode
            if (status !in 200..299) {
                val said = c.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                throw WalletClient.Refused(status, if (status == 404 && !said.contains(coin.title)) "This tetnic has no ${coin.title} wallets yet. It needs a newer version." else WalletClient.refusal(status, said))
            }
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    companion object {
        fun parseList(coin: Coin, json: String, tetnic: String): CoinWallets {
            val o = JSONObject(json)
            val t = o.optJSONObject("trial")
            val a = o.optJSONArray("wallets")
            return CoinWallets(coin, o.optBoolean("on", true), o.optString("network", "mainnet"),
                t?.let { CoinTrial(it.optString("why").ifBlank { null }, it.optBoolean("may_send", true)) },
                if (a == null) emptyList() else (0 until a.length()).map { i -> a.getJSONObject(i).let { w ->
                    val (have, pending) = if (coin == Coin.BTC) w.optLong("confirmed_sats").toString() to w.optLong("unconfirmed_sats").toString() else w.optString("wei", "0") to "0"
                    CoinPurse(coin, w.getString("address"), w.optString("name").ifBlank { coin.title }, tetnic, coin.units(have), coin.units(pending),
                        w.optString("balance_error").ifBlank { null }) } })
        }

        fun parseSent(coin: Coin, json: String): CoinSent = JSONObject(json).let { o ->
            val r = o.optJSONObject("sent") ?: o
            if (coin == Coin.BTC) CoinSent(r.getString("txid"), coin.units(r.getLong("sats").toString()), coin.units(r.optLong("fee_sats").toString()),
                o.optBoolean("already"), o.optString("note").ifBlank { null }, null)
            else CoinSent(r.getString("hash"), coin.units(r.getString("wei")), r.optString("most_fee_wei").ifBlank { null }?.let { coin.units(it) },
                o.optBoolean("already"), null, r.optString("explorer").ifBlank { null })
        }

        /** The wallets of both coins on every tetnic this phone has a key for. A tetnic without them, or with the coin off, adds nothing. */
        fun readAll(mine: List<TetnicEntry>): List<Pair<TetnicEntry, CoinWallets>> =
            mine.distinctBy { it.url.trimEnd('/') + "\n" + it.token }.flatMap { e -> Coin.entries.map { e to it } }.parallelStream().map { (e, c) ->
                e to runCatching { CoinClient(e, c).list() }.getOrNull()
            }.toList().mapNotNull { (e, w) -> w?.let { e to it } }
    }
}
