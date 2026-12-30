package io.vogsphere.tetnic.wallet.wallet

import android.content.Context
import org.json.JSONObject
import java.math.BigDecimal
import java.math.MathContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Currency
import java.util.Locale

/*
 * What the wallets are worth in the person's own money. Display only: no amount that is signed or paid is ever made from a price.
 */

/** One unit of a currency in the local money, as a tetnic answered it. [value] null: no price, and [reason] says why. */
data class Price(val asset: String, val id: String?, val name: String?, val value: BigDecimal?, val source: String, val reason: String?, val traded: BigDecimal?)

/** How a currency's amounts are shown: in its own units, in the local money, or both. Each currency has its own. */
enum class MoneyView { Units, Local, Both;
    fun next() = entries[(ordinal + 1) % entries.size]
}

object Money {
    /** A group's currency id: "tc1:" and the base58 of its chain id ([TetnicEntry.keychainRoot], hex). Null when it is not one. */
    fun currencyId(keychainRoot: String): String? {
        val h = keychainRoot.trim().lowercase()
        if (h.length != 64 || h.any { it !in "0123456789abcdef" }) return null
        return "tc1:" + WalletSend.base58Encode(ByteArray(32) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() })
    }

    /** The phone's own money, unless the person chose another. */
    fun localFiat(context: Context): String =
        context.getSharedPreferences("money", Context.MODE_PRIVATE).getString("fiat", null)
            ?: runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrNull() ?: "USD"

    fun setLocalFiat(context: Context, code: String) =
        context.getSharedPreferences("money", Context.MODE_PRIVATE).edit().putString("fiat", code.uppercase()).apply()

    fun view(context: Context, currency: String): MoneyView =
        context.getSharedPreferences("money", Context.MODE_PRIVATE).getString("view:$currency", null)
            ?.let { v -> MoneyView.entries.firstOrNull { it.name == v } } ?: MoneyView.Both

    fun setView(context: Context, currency: String, v: MoneyView) =
        context.getSharedPreferences("money", Context.MODE_PRIVATE).edit().putString("view:$currency", v.name).apply()

    /** The local value of [amount] units, or null without a price. */
    fun worth(amount: BigDecimal, p: Price?): BigDecimal? = p?.value?.let { amount.multiply(it, MathContext.DECIMAL64) }

    /** Prices from the first of [from] that answers; keyed by what was asked (a currency id or a code). */
    fun prices(from: List<TetnicEntry>, fiat: String, asked: List<String>): Map<String, Price> {
        var last: Exception? = null
        for (e in from.distinctBy { it.url.trimEnd('/') }) {
            try { return parse(get(e, fiat, asked), asked) } catch (x: Exception) { last = x }
        }
        if (last != null && from.isNotEmpty()) throw last
        return emptyMap()
    }

    private fun get(e: TetnicEntry, fiat: String, asked: List<String>): String {
        val q = "fiat=" + URLEncoder.encode(fiat, "UTF-8") + "&assets=" + URLEncoder.encode(asked.joinToString(","), "UTF-8")
        val c = URL(e.url.trimEnd('/') + "/api/prices?" + q).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        c.setRequestProperty("Accept", "application/json")
        try {
            if (c.responseCode !in 200..299) throw WalletClient.Refused(c.responseCode, "This tetnic gives no prices yet.")
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    fun parse(json: String, asked: List<String>): Map<String, Price> {
        val a = JSONObject(json).optJSONArray("prices") ?: return emptyMap()
        val out = HashMap<String, Price>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            fun dec(x: Any?) = (x as? String)?.toBigDecimalOrNull() ?: (x as? Number)?.let { BigDecimal(it.toString()) }
            val p = Price(o.getString("asset"), o.optString("id").ifBlank { null }, o.optString("name").ifBlank { null },
                if (o.isNull("value")) null else dec(o.opt("value")), o.optString("source"), o.optString("reason").ifBlank { null },
                o.optJSONObject("exchange")?.let { if (it.isNull("value")) null else dec(it.opt("value")) })
            // An answer names the currency by code and, for a tetnic currency, by id: found under what was asked.
            val key = asked.firstOrNull { it == p.id } ?: asked.firstOrNull { it.equals(p.asset, ignoreCase = true) } ?: p.asset
            out[key] = p
        }
        return out
    }

    /** "₱1,234.50" in the local money. */
    fun local(v: BigDecimal?, fiat: String): String {
        if (v == null) return "—"
        val f = java.text.NumberFormat.getCurrencyInstance(Locale.getDefault())
        runCatching { f.currency = Currency.getInstance(fiat) }
        f.maximumFractionDigits = if (v.abs() < BigDecimal.ONE && v.signum() != 0) 4 else 2
        return f.format(v)
    }
}
