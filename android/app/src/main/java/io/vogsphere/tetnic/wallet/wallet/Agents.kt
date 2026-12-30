package io.vogsphere.tetnic.wallet.wallet

/**
 * My agents: the agents the person runs, on the machines they have keys in.
 *
 * The rule: a living agent gets its own key, with its own memory space, wallet and exchange
 * data. So an agent is known to the phone by its key: the key's label is the agent's name, and what the key has
 * spent is what the agent has spent. Nothing here invents an agent the phone has no key for.
 *
 * The design rules this obeys: **R1** a gap is a gap — an agent with no usage answer has no number, not zero;
 * **R2** say who is missing; **R4** never add two currencies — an agent's money is per coin, and tokens are never
 * added to coins; **R6** sums are made on the phone, each tetnic asked with its own key.
 */
data class AgentRow(
        val name: String,
        val keyLabel: String,
        val machine: String,
        val revoked: Boolean,
        /** Null when the tetnic did not answer: a gap, not a zero (R1). */
        val tokensIn: Long?,
        val tokensOut: Long?,
        val calls: Long?,
        /** The agent's own money, per coin. Never summed across coins (R4). */
        val money: List<Pair<String, Double>>)
{
    val spent: Long? get() = tokensIn?.plus(tokensOut ?: 0L)
}

object Agents
{
    /** The app's own key: the id `TetnicsState.addBuiltIn` gives it on every phone. */
    const val PHONE_KEY_PREFIX = "built-in-phone"

    /** True for the key that is this app, given a key's id. */
    fun isPhoneKey(id: String): Boolean = id.startsWith(PHONE_KEY_PREFIX)

    /**
     * One row per key that names an agent. `keys` are the person's own keys on one machine; `usage` is that machine's
     * usage answer, keyed by the same label. A key with no usage line is a row with gaps, not a row of zeros.
     */
    fun of(machine: String, keys: List<KeyRow>, usage: List<TokenUsage>): List<AgentRow>
    {
        // The phone's own key is this app, not an agent: it is excluded by its id, not by a label a person can type.
        val agents = keys.filter { it.self && it.label.isNotBlank() && !isPhoneKey(it.hash) }
        return agents.map { k ->
            // Join by the label only when it is unique: two keys with the same name cannot share one usage line, and
            // giving both the first one's numbers is a fabricated number (Claude, 2026-12-20). A repeated label is a gap.
            val sameName = agents.count { it.label == k.label }
            val u = if (sameName > 1) null else usage.firstOrNull { it.label == k.label || it.name == k.label }
            AgentRow(
                    name = k.label,
                    keyLabel = k.label,
                    machine = machine,
                    revoked = k.revoked,
                    tokensIn = u?.tokensIn?.sum(),
                    tokensOut = u?.tokensOut?.sum(),
                    calls = u?.calls?.sum(),
                    money = k.money.map { it.currency to it.amount.toDouble() })
        }.sortedByDescending { it.spent ?: -1L }
    }

    /** R2: the missing are named, not counted away. */
    fun countedWords(rows: List<AgentRow>): String
    {
        val silent = rows.filter { it.calls == null && !it.revoked }.map { it.name }
        return if (silent.isEmpty()) "${rows.size} agents"
        else "${rows.size} agents — no answer from: ${silent.joinToString(", ")}"
    }

    /** One agent's line: what it spent, and its money per coin, never added (R4). */
    fun words(row: AgentRow): String
    {
        val spent = when
        {
            // A revoked key is said as revoked, and nothing else: its past spending is not what the person asks.
            row.revoked -> "revoked"
            row.spent == null -> "no answer from ${row.machine}"
            else -> { val s = row.spent!!; "${Fleet.tokens(s.toDouble())} tokens · ${Fleet.tokens((row.calls ?: 0).toDouble())} calls" }
        }
        val money = if (row.money.isEmpty()) "" else " · " + row.money.joinToString(" · ") { (coin, v) -> "${Groups.coinAmount(v)} $coin" }
        // The name first: a list of lines without names is a puzzle, and the machine is not the agent's name.
        return "${row.name} · $spent$money"
    }

    fun sentence(rows: List<AgentRow>): String = when
    {
        rows.isEmpty() -> "No agents with a key of their own yet. An agent is a key: give one a key and it shows here."
        else -> "${countedWords(rows)}, on ${rows.map { it.machine }.distinct().size} machine(s)."
    }
}
