package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

/** What is on an access key, as `GET /user/balance.json` says it. Amounts come in billionths of a coin. */
data class KeyBalance(
    /** Who pays for the next call: a plan, loaded value, or nobody (null). */
    val coveredBy: String?,
    /** The group this key belongs to when the tetnic asked is of another one; then nothing else is known here. */
    val home: String?,
    val left: List<Left>,
    val plans: List<Plan>,
    val loads: List<Load> = emptyList(),
    /** Plans of this tetnic that the key does not have; told from build 213. */
    val offers: List<Plan> = emptyList(),
) {
    /** [amount] is what is left of everything that was ever [loaded]. */
    data class Left(val currency: String, val amount: BigDecimal, val loaded: BigDecimal = amount) {
        val used: BigDecimal get() = (loaded - amount).max(BigDecimal.ZERO)
        val part: Float get() = if (loaded.signum() <= 0) 0f else (amount.toDouble() / loaded.toDouble()).toFloat().coerceIn(0f, 1f)
    }
    /** [included]: tokens that the fee of one period covers, 0 for none or no limit. */
    data class Plan(val name: String, val free: Boolean, val until: String?, val id: String = name, val included: Long = 0,
                    val includedUsed: Long? = null, val includedEvery: String = "", val about: String = "", val currency: String = "", val fee: Pair<String, String>? = null, val prices: List<String> = emptyList(),
                    /** The same prices as numbers, for a picture: coins for a million tokens. */
                    val rates: List<Rate> = emptyList())
    /** What a plan asks for a million tokens read and written by [what]; null where the plan names no number. */
    data class Rate(val what: String, val read: BigDecimal?, val written: BigDecimal?)
    data class Load(val at: String, val amount: BigDecimal, val currency: String, val note: String)

    /** The plan that pays for the next call, when one of the key's plans does. */
    val applies: Plan? get() = plans.firstOrNull { coveredBy?.contains(it.id) == true }

    /**
     * Which plan applies now, in a sentence; null when no plan of the key does. The tetnic's rule: of several plans the cheapest
     * one that pays applies, and a free plan means the key never runs out.
     */
    fun planSentence(): String? = applies.let { now -> when {
        now != null && now.free -> "${now.name} applies now. It is free, so this key never runs out."
        now != null && plans.size > 1 -> "${now.name} applies now: of several plans, the cheapest one that pays."
        now != null -> "${now.name} applies now."
        coveredBy?.startsWith("loaded value") == true -> "No plan pays now: every call takes from the currency on this key."
        else -> null
    } }

    /** The highest price for a million tokens among [all] plans: the full length of a bar. */
    companion object {
        fun dearest(all: List<Plan>): Double = all.flatMap { it.rates }.flatMap { listOfNotNull(it.read, it.written) }.maxOfOrNull { it.toDouble() } ?: 0.0
        private fun money(x: JSONObject, k: String) = BigDecimal(x.optString(k, "0").ifBlank { "0" }).movePointLeft(9)

        fun values(o: JSONObject): List<Left> = o.optJSONArray("values")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
            .map { Left(it.optString("currency"), money(it, "left"), money(it, "loaded").max(money(it, "left"))) }

        fun parse(json: String): KeyBalance {
            val o = JSONObject(json)
            fun text(x: JSONObject, k: String) = if (x.isNull(k)) null else x.optString(k).ifBlank { null }
            fun <T> each(a: JSONArray?, f: (JSONObject) -> T) = if (a == null) emptyList() else (0 until a.length()).map { f(a.getJSONObject(it)) }
            return KeyBalance(
                text(o, "covered_by"), text(o, "home"),
                values(o),
                each(o.optJSONArray("plans")) { Plan(text(it, "name") ?: it.optString("plan"), it.optBoolean("free"), text(it, "until")?.take(10), it.optString("plan"), it.optLong("included_tokens"))
                    .let { p -> it.optJSONObject("terms")?.let { t -> terms(t, p) } ?: p }.copy(includedUsed = if (it.has("included_used")) it.optLong("included_used") else null) },
                each(o.optJSONArray("last_loads")) { Load(it.optString("time"), money(it, "amount"), it.optString("currency"), it.optString("note")) },
                each(o.optJSONArray("offers")) { terms(it, Plan(it.optString("name"), false, text(it, "ends")?.take(10), it.optString("id"))) },
            )
        }

        /** Every plan of a tetnic that is offered now, as an administrator sees it. */
        fun allPlans(json: String): List<Plan> = JSONObject(json).optJSONArray("plans")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
            .filter { it.optBoolean("active", true) }.map { terms(it, Plan(it.optString("name"), false, if (it.isNull("ends")) null else it.optString("ends").take(10).ifBlank { null }, it.optString("id"))) }

        /** A plan as its administrator wrote it, read into [p]: fee, what is included, and the price of each kind of use. */
        private fun terms(t: JSONObject, p: Plan): Plan {
            val fee = t.optJSONObject("fee"); val inc = t.optJSONObject("included"); val use = t.optJSONArray("use")
            val lines = (0 until (use?.length() ?: 0)).map { use!!.getJSONObject(it) }
            val coin = if (t.optString("currency") == "TET") "root" else "group"
            fun whatOf(u: JSONObject) = u.optString("for").let { when { it == "*" -> "Everything"; it == "model:*" -> if (lines.count { l -> l.optString("for").startsWith("model:") } > 1) "Every other model" else "Every model"; it == "method:*" -> "Every method"; else -> it.substringAfter(':').removeSuffix("*") } }
            return p.copy(rates = lines.filter { !it.optBoolean("free") }.map { u -> Rate(whatOf(u), u.optString("read").trim().toBigDecimalOrNull(), u.optString("written").trim().toBigDecimalOrNull()) }, about = t.optString("about"), currency = coin, fee = fee?.let { it.optString("amount") to it.optString("every") },
                included = inc?.optLong("tokens") ?: p.included, includedEvery = inc?.optString("every") ?: "", free = lines.isNotEmpty() && lines.all { it.optBoolean("free") } && fee == null,
                prices = lines.filter { !it.optBoolean("free") }.map { u ->
                    val what = u.optString("for").let { when { it == "*" -> "Everything"; it == "model:*" -> if (lines.count { l -> l.optString("for").startsWith("model:") } > 1) "Every other model" else "Every model"; it == "method:*" -> "Every method"; else -> it.substringAfter(':').removeSuffix("*") } }
                    "$what: ${u.optString("read")} read, ${u.optString("written")} written, for a million tokens"
                })
        }
    }
}
