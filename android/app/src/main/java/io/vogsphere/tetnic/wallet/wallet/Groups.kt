package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject

/**
 * My groups: the consensus groups the person has keys in, and what the phone can see of each.
 *
 * The rules from `memory/topics/p1r1/app-views/design/Views.tex` that this file exists to obey:
 * **R1** a gap is a gap, never a zero; **R2** say who is missing, by name; **R4** never add two currencies — a group's
 * money is that group's, and two groups' balances are never summed; **R6** sums are made on the phone, each tetnic
 * asked with its own key; **R7** one slow machine never holds up the page.
 *
 * The app knows a group by the keychain root its members share: that is what a key is for. It does not know the
 * group's full member list — a tetnic answers for itself — so "of N" is what the phone has keys for, and the page
 * says so rather than implying it knows the group's size.
 */
data class GroupRow(
        val keychainRoot: String,
        val name: String,
        val machines: List<MachineSum>,
        /** Members the phone has keys for and could not reach in this window. */
        val missing: List<String>,
        /** The currencies this group trades, as the phone saw them. Never added together. */
        val balances: List<Pair<String, Double>>)
{
    val reached: Int get() = machines.count { it.reached }
    val total: Int get() = machines.size + missing.size
}

object Groups
{
    /**
     * A money amount the way a person reads it: whole coins with a thousands separator, small ones with enough
     * digits to be a real amount. `Fleet.tokens` is for token counts and rounds a fraction of a coin to zero, so it
     * is not used here — 0.0004 BTC is an amount, "0 BTC" is a lie.
     */
    fun coinAmount(value: Double): String
    {
        // A key can be in debt: the minus is shown, never dropped (Claude, 2026-12-20).
        if (value < 0) return if (value > -0.000001) "under 0.000001" else "-" + coinAmount(-value)
        return when
        {
            value >= 1000 -> String.format(java.util.Locale.US, "%,.0f", value)
            value >= 1 -> String.format(java.util.Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
            // Below the smallest digit we print, the truth is "less than this", not "0" and not "0.".
            value > 0 && value < 0.000001 -> "under 0.000001"
            value > 0 -> String.format(java.util.Locale.US, "%.6f", value).trimEnd('0')
            else -> "0"
        }
    }

    /** A short, stable name for a group: the first four characters of the keychain root, which is what a person can read. */
    fun nameOf(keychainRoot: String): String =
            if (keychainRoot.isBlank()) "no keychain" else keychainRoot.take(5).uppercase()

    /**
     * Build the rows. `answers` are the fleet answers for every entry the phone has; a group with no answers at all is
     * still a row — an empty group is a fact about the phone's keys, not a zero (R1).
     */
    fun of(groups: List<io.vogsphere.tetnic.wallet.data.KeychainGroup>, answers: List<Answer>): List<GroupRow> =
            groups.map { g ->
                val inGroup = answers.filter { it.group == g.keychainRoot }
                val reached = inGroup.filter { it.reached }
                val machines = if (reached.isEmpty()) emptyList() else Fleet.machines(reached, FleetWindow.of(FleetRange.TwentyFourHours, 0L), 0L).machines
                GroupRow(
                        keychainRoot = g.keychainRoot,
                        name = nameOf(g.keychainRoot),
                        machines = machines,
                        missing = inGroup.filter { !it.reached }.map { it.host },
                        balances = emptyList())
            }

    /** "3 of 4 — not reached: host7" (R2: the missing are named, not counted away). */
    fun countedWords(row: GroupRow): String =
            "${row.reached} of ${row.total}" + (if (row.missing.isEmpty()) "" else " — not reached: ${row.missing.joinToString(", ")}")

    /**
     * The money line. Each currency on its own, never added (R4); a group with no trades says so, and does not show 0
     * as if a zero were a balance.
     */
    fun moneyWords(row: GroupRow): String = when
    {
        row.balances.isEmpty() -> "no trades seen"
        else -> row.balances.joinToString(" · ") { (coin, value) -> "${coinAmount(value)} $coin" }
    }

    /** The one sentence for the page. */
    fun sentence(rows: List<GroupRow>): String = when
    {
        rows.isEmpty() -> "No groups yet. Add a tetnic and its group shows here."
        rows.size == 1 -> "One group, ${countedWords(rows[0])} machines answering."
        else -> "${rows.size} groups, ${rows.sumOf { it.reached }} of ${rows.sumOf { it.total }} machines answering."
    }
}

/**
 * A seat of the group, as `GET /status.json` answers it (Claude, 2026-12-20, reading the server):
 * `id`, `self`, `in_touch`, `epochs_behind`. **There is no name and no address in the answer**, so the page shows the
 * id and invents nothing. `in_touch` and `epochs_behind` are absent when the context has no p2p — a gap, said as a gap.
 */
data class Seat(val id: String, val self: Boolean, val inTouch: Boolean?, val epochsBehind: Long?)
{
    private val short get() = id.take(10)

    fun words(): String = when
    {
        inTouch == null -> "$short · ${if (self) "this tetnic · reach not reported" else "reach not reported"}"
        inTouch -> "$short · in touch" + (epochsBehind?.takeIf { it > 0 }?.let { " · $it epochs behind" } ?: "")
        else -> "$short · not in touch"
    }
}

object Status
{
    fun seats(json: String): List<Seat>
    {
        val a = runCatching { JSONObject(json).optJSONArray("members") }.getOrNull() ?: return emptyList()
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Seat(
                    id = o.optString("id"),
                    self = o.optBoolean("self"),
                    inTouch = if (o.has("in_touch") && !o.isNull("in_touch")) o.optBoolean("in_touch") else null,
                    epochsBehind = if (o.has("epochs_behind") && !o.isNull("epochs_behind")) o.optLong("epochs_behind") else null)
        }
    }

    /** R2: the missing are named — by id, because the tetnic gives no name. */
    fun countedWords(seats: List<Seat>): String
    {
        // Only a reported `true` counts as in touch. An unreported reach is named apart, never counted in (Claude,
        // 2026-12-20): "5 of 5 in touch" when nothing was reported is a lie the shape of a number.
        val inTouch = seats.filter { it.inTouch == true }
        val out = seats.filter { it.inTouch == false }
        val quiet = seats.filter { it.inTouch == null }
        val parts = mutableListOf<String>()
        if (out.isNotEmpty()) parts.add("not in touch: " + out.joinToString(", ") { it.id.take(10) })
        if (quiet.isNotEmpty()) parts.add("reach not reported: " + quiet.joinToString(", ") { seat -> seat.id.take(10) })
        return "${inTouch.size} of ${seats.size} seats in touch" + (if (parts.isEmpty()) "" else " — " + parts.joinToString(" — "))
    }
}
