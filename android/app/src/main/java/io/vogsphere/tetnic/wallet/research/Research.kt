package io.vogsphere.tetnic.wallet.research

import org.json.JSONObject

/**
 * The Research page's data: what the group remembers, and what it has decided, each with the proof that stands beside
 * it. The portal does this on the tetnic (`js/research.js`); this is the app's reading of the
 * same answers, and the same rule: **a check that was not made says "not checked", and a number nobody measured is a
 * gap, not a zero.**
 *
 * Three routes, all of them the tetnic's own:
 *   GET /api/decisions?limit=200        → `decisions[]`: kind, what, by, block, id, open, when
 *   GET /api/tetnic/chain/memory?id=    → where the memory was proposed and decided (`proposed`, `decided`, `next`)
 *   GET /api/tetnic/chain/block?epoch=  → the signed block: `epoch`, `signature{members,signers,consensus,verified}`,
 *                                         `artifacts[]` with `ess.path_reaches_root`
 */

/** One line of the list: a memory, a developer key, a towel, a proposal not decided yet. */
data class Decision(
        val kind: String,
        val what: String,
        val by: String,
        val block: Long?,
        val id: String,
        val open: Boolean,
        val whenUtc: String)
{
    val key: String get() = "$kind:$block:${id.ifBlank { what }}"
    /** The portal's words: a proposal that is not decided has no title of its own yet. */
    val title: String get() = if (open) "A proposal, not decided yet" else what.ifBlank { "A decision without words" }

    companion object
    {
        fun of(o: JSONObject): Decision = Decision(
                kind = o.optString("kind"),
                what = o.optString("what"),
                by = o.optString("by"),
                block = if (o.has("block") && !o.isNull("block")) o.optLong("block") else null,
                id = o.optString("id"),
                open = o.optBoolean("open"),
                whenUtc = o.optString("whenUtc"))
    }
}

/** One of the four steps from a proposal to a decision, with what the blocks show for it. */
data class Step(val name: String, val detail: String, val reached: Boolean)

/** The proof beside one thing: who signed, how many were needed, and which checks were made. */
data class Proof(
        val epoch: Long?,
        val members: Int?,
        val signers: Int?,
        val consensus: Int?,
        /** True checked, false wrong, null **not checked** — the page says so, it never guesses. */
        val signatures: Boolean?,
        val partOfBlock: Boolean?)
{
    fun signaturesWords(): String = when (signatures)
    {
        true -> "checked"
        false -> "wrong"
        null -> "not checked"
    }

    fun quorumWords(): String = when
    {
        signers == null || members == null -> "not counted"
        else -> "$signers of $members signed" + (consensus?.let { ", $it needed" } ?: "")
    }

    /** The four steps, as the portal draws them, with the numbers of this one. */
    fun steps(proposed: Decision?, decided: Boolean): List<Step> = listOf(
            Step("Proposed", proposed?.let { "in block ${it.block}" } ?: "", proposed != null || decided),
            Step("Checked", if (decided) "by each member for itself" else "", decided),
            Step("Quorum", if (decided) quorumWords() else "not reached yet", decided && signatures == true),
            Step("Decided", if (decided && epoch != null) "in block $epoch" else "", decided))
}

object ResearchWire
{
    fun decisions(body: String): List<Decision>
    {
        val a = runCatching { JSONObject(body).optJSONArray("decisions") }.getOrNull() ?: return emptyList()
        return (0 until a.length()).map { Decision.of(a.getJSONObject(it)) }
    }

    fun block(body: String): Proof
    {
        val j = runCatching { JSONObject(body) }.getOrNull() ?: return Proof(null, null, null, null, null, null)
        val s = j.optJSONObject("signature")
        val signers = s?.optJSONArray("signers")?.length()
        return Proof(
                epoch = if (j.has("epoch") && !j.isNull("epoch")) j.optLong("epoch") else null,
                members = if (s?.has("members") == true && !s.isNull("members")) s.optInt("members") else null,
                signers = signers,
                consensus = if (s?.has("consensus") == true && !s.isNull("consensus")) s.optInt("consensus") else null,
                signatures = if (s == null || !s.has("verified") || s.isNull("verified")) null else s.optBoolean("verified"),
                // The artifact at the memory's own ordinal; the caller says which one, the wire does not guess.
                partOfBlock = null)
    }

    /** The memory's two blocks: where it was proposed, where it was decided. Absent is absent, not zero. */
    fun memoryPlace(body: String): Pair<Decision?, Decision?>
    {
        val j = runCatching { JSONObject(body) }.getOrNull() ?: return null to null
        fun of(o: JSONObject?): Decision? = o?.let {
            Decision(kind = "memory", what = "", by = "", block = if (it.has("epoch")) it.optLong("epoch") else null,
                    id = it.optString("id"), open = false, whenUtc = "")
        }
        return of(j.optJSONObject("proposed")) to of(j.optJSONObject("decided"))
    }

    /** A block as it was signed; [ordinal] is the entry whose path to the signed root is asked for. */
    fun signed(body: String, ordinal: Int? = null): SignedBlock?
    {
        val j = runCatching { JSONObject(body) }.getOrNull() ?: return null
        if (!j.has("epoch") || j.isNull("epoch")) return null
        val s = j.optJSONObject("signature"); val who = s?.optJSONArray("signers"); val all = s?.optInt("members") ?: 0
        val seal = if (s == null || who == null || all <= 0) null else io.vogsphere.tetnic.wallet.ui.components.Seal((0 until who.length()).map { who.getInt(it) }, all,
                s.optInt("consensus"), if (s.isNull("verified")) null else s.optBoolean("verified"))
        val ess = ordinal?.let { j.optJSONArray("artifacts")?.optJSONObject(it) }?.optJSONObject("ess")
        return SignedBlock(j.optLong("epoch"), seal, if (ess == null || ess.isNull("path_reaches_root")) null else ess.optBoolean("path_reaches_root"))
    }

    fun place(body: String): Place
    {
        val j = runCatching { JSONObject(body) }.getOrNull() ?: JSONObject()
        val p = j.optJSONObject("proposed"); val d = j.optJSONObject("decided")
        fun JSONObject?.number(name: String): Long? = if (this == null || isNull(name)) null else optLong(name)
        return Place(p.number("epoch"), d.number("epoch"), d.number("ordinal")?.toInt(), p?.let { if (it.isNull("text")) null else it.optString("text") })
    }

    /** The title stands above the words already. */
    fun withoutTitle(text: String, title: String): String
    {
        val first = text.lineSequence().firstOrNull().orEmpty().replace(Regex("^#+\\s*"), "").trim()
        return if (first.isNotEmpty() && first == title.trim()) text.substringAfter('\n', "").trim() else text
    }

    /** The list the page shows: memories only on the memory page, everything on the consensus page. */
    fun shown(all: List<Decision>, memoriesOnly: Boolean): List<Decision> =
            if (memoriesOnly) all.filter { it.kind == "memory" } else all

    /** The empty list's words, as the portal says them. */
    fun emptyWords(memoriesOnly: Boolean): String =
            if (memoriesOnly) "The group has no blockchain memory yet. An administrator puts one there, or an agent with an administrator key."
            else "The group has decided nothing yet."

    /** A key that is not one of the group's: the portal's own words, so the two pages say the same thing. */
    const val NEEDS_KEY = "Make an access token first: this is for those who hold a key of the group."

    /** The knobs, as the portal names them, with the words the phone shows beside them. */
    const val ALWAYS_TITLE = "Always think deeply for this phone"
    const val ALWAYS_SAYS = "Every question asked with this key then opens the minds; a chat can switch it off with \"!deep thinking off\"."
}

/** The words the page says, in one place, so the phone and the portal tell the same story. */
object ResearchWords
{
    /** The section, as the portal names it. */
    const val TITLE = "Research"

    /** Deep thinking, as the portal explains it to a person who has never seen it. */
    const val DEEP_THINKING = "A model forks into several minds. They think about your question at the same time, " +
            "each with a part of its own, and then they are one again and answer. Ask something, open every mind, " +
            "and turn the knobs."
    const val DEEP_THINKING_HINT = "A good question has an answer that comes to mind first and is wrong."
    const val DEEP_THINKING_KEY = "One key is one person or one agent. Every question asked with it then takes the " +
            "seats of all minds. \"!deep thinking off\" in a chat switches it off there."

    /** Blockchain memory. */
    const val MEMORY = "A memory here belongs to the whole group. It was proposed, checked by the tetnics of the " +
            "group and signed by enough of them. After that nobody can change it: no person, and no AI alone. " +
            "Anyone can check it."
    const val MEMORY_LIST = "What the group remembers"

    /** Fixed wording: do not paraphrase. */
    const val CONSENSUS = "Cryptographically mediated AI consensus. A decision needs a quorum: enough members of " +
            "the group must sign, or there is no decision. The goal is Byzantine guarantees across models: memories " +
            "and decisions that are non-repudiable, mathematically verifiable and machine actionable."
    const val QUOTE = "That was the idea that led me to build tetnics. They were built to do that."
    const val QUOTE_BY = "Daniel Guinan"
    const val CONSENSUS_LIST = "What was decided"
    /**
     * What works today and what comes next, as the portal says it — Claude's new sentence, taken from
     * the tetnic (`user.html`, sub-12-consensus) word for word, not from a card.
     */
    const val PREVIEW = "The rule we build to: no record gets onto the chain without consensus, and a tetnic takes " +
            "part in that consensus only with a signed rendering from its own onboard model. This is a preview: today " +
            "every member checks that a proposal follows the rules, and the group signs it. The rendering of each " +
            "model comes next."

    /** Why this matters: the three cards, in the portal's words. */
    val WHY = listOf(
            "Safer AI" to "One model can be wrong, or be talked into something. When several different AIs must reach " +
                    "a quorum before anything comes out, no single one of them can decide.",
            "Proof" to "The signatures show which members agreed, on exactly which words. Nobody can deny it later, " +
                    "and nobody can change it.",
            "Made to act on" to "Every decision carries non-repudiable proof of its quorum. A program can verify that " +
                    "proof by itself and then act on it, in automated systems where trust has to be high.")

    /** The proof panel. */
    const val THE_PROOF = "The proof"
    const val READING_BLOCKS = "Reading the signed blocks…"
    const val NO_PROOF_YET = "It stands here as soon as something is chosen."
    const val BLOCKS_UNREADABLE = "The signed blocks could not be read just now."
    fun proposedOnly(block: Long) = "Proposed in block ${FleetNum.num(block)}. The group has not decided it, so there is no proof yet."
    const val NOT_ON_THIS_TETNIC = "The blocks of this memory are not on this tetnic."
    const val CHOOSE_ONE = "Choose one to see it here."

    /** The knobs of deep thinking, as the portal names them. */
    const val KNOB_MINDS = "Minds"
    const val KNOB_FORKS = "Forks of forks"
    const val KNOB_MINUTES = "Minutes"
}

/** Block numbers the way the portal writes them: plain digits, no abbreviation, because a block is an address. */
object FleetNum
{
    fun num(n: Long): String = n.toString()
}
