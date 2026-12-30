package io.vogsphere.tetnic.wallet.data

import android.content.Context
import io.vogsphere.tetnic.wallet.model.Currency
import io.vogsphere.tetnic.wallet.model.CurrencyId
import io.vogsphere.tetnic.wallet.model.Venue
import org.json.JSONArray
import org.json.JSONObject

/**
 * keychain root hash -> currency facts from the currency's own servers or a tetnic. Results are cached; a name
 * is shown as unverified.
 */
interface CurrencyDirectory {
    suspend fun lookup(id: CurrencyId): Currency?
}

/** The user's own list of known exchanges (APP-R4): add by URL, remove, survives restarts. */
class VenueStore(context: Context) {
    private val prefs = context.getSharedPreferences("venues", Context.MODE_PRIVATE)

    fun all(): List<Venue> {
        val raw = prefs.getString("list", null) ?: return emptyList()
        val a = JSONArray(raw)
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Venue(o.getString("url"), o.optString("currency").takeIf { it.isNotBlank() }?.let(::CurrencyId), o.getString("label"))
        }
    }

    fun add(v: Venue) = save(all().filterNot { it.baseUrl == v.baseUrl } + v)
    fun remove(url: String) = save(all().filterNot { it.baseUrl == url })

    private fun save(list: List<Venue>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("url", it.baseUrl).put("label", it.label).put("currency", it.currency?.hash ?: "")) }
        prefs.edit().putString("list", a.toString()).apply()
    }
}
