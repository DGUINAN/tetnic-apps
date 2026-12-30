package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject

/**
 * One decision of the group as a tetnic lists them (`GET /api/decisions`): a memory of the shared space, what a developer key
 * may do, or a towel that was installed. [whenMs] is null where the chain gives only the block. An [open] one was proposed
 * and is not decided yet; it has no text until then.
 */
data class Decision(val kind: String, val what: String, val block: Long, val whenMs: Long?, val by: String, val link: String, val id: String, val open: Boolean) {
    val title: String get() = when { open -> "A proposal, not decided yet"; what.isNotBlank() -> what; else -> "A decision without words" }
    /** What tells two rows apart in a list. */
    val key: String get() = "$kind:$block:${id.ifBlank { what }}"
}

/** Something that waits on the person who holds this phone. [where] says which page handles it. */
data class Need(val kind: Kind, val title: String, val below: String, val tetnic: String? = null) {
    enum class Kind { KeyEmpty, KeyLow, Messages, Proposals, SweepFailed }
}

object Decisions {
    /** Below this part of what was loaded, a key "runs low". A choice of the app, not a number of the tetnic. */
    const val LOW = 0.10f

    fun parse(json: String): List<Decision> = JSONObject(json).optJSONArray("decisions").let { a ->
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { o ->
            fun text(k: String) = if (o.isNull(k)) "" else o.optString(k)
            Decision(text("kind"), text("what"), o.optLong("block", -1), if (o.isNull("whenUtc")) null else o.optLong("whenUtc").takeIf { it > 0 },
                text("by"), text("link"), text("id"), o.optBoolean("open"))
        } }

    /** The sources the tetnic could not read just now; the list is then not complete. */
    fun unread(json: String): List<String> = JSONObject(json).optJSONArray("unread").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) } }

    fun kindWord(d: Decision): String = when (d.kind) { "memory" -> "memory"; "devkey" -> "developer key"; "towel" -> "towel"; else -> d.kind.ifBlank { "decision" } }

    /** 0 all, 1 open, 2 decided. */
    fun chosen(all: List<Decision>, which: Int): List<Decision> = when (which) { 1 -> all.filter { it.open }; 2 -> all.filter { !it.open }; else -> all }

    /**
     * What waits on this person, from what the phone has already read. [keys]: each saved key with its name and what is left on
     * it (null: not read yet, which is no reason to worry anybody). [messages]: the queue of the chosen key. Most urgent first.
     */
    fun needs(keys: List<Triple<String, String, KeyBalance?>>, messages: List<QueuedMessage>, decisions: List<Decision>, sweepFailed: List<String> = emptyList()): List<Need> {
        val out = mutableListOf<Need>()
        sweepFailed.forEach { out += Need(Need.Kind.SweepFailed, "A sweep failed", "The wallet $it could not be emptied. Look at it in Wallet.") }
        keys.forEach { (id, name, left) ->
            if (left == null || left.home != null) return@forEach
            val had = left.left.filter { it.loaded.signum() > 0 }
            when {
                left.coveredBy == null -> out += Need(Need.Kind.KeyEmpty, "$name is used up", "Nothing pays for its next call. Load it, or give it a plan.", id)
                left.plans.isEmpty() && had.isNotEmpty() && had.all { it.part < LOW } -> out += Need(Need.Kind.KeyLow, "$name runs low",
                    "Less than a tenth of what was loaded is left.", id)
            }
        }
        val waiting = messages.count { it.toMe == true && !it.delivered }
        if (waiting > 0) out += Need(Need.Kind.Messages, if (waiting == 1) "A message to you waits" else "$waiting messages to you wait", "Not yet read by the conversation they were written to.")
        val open = decisions.count { it.open }
        if (open > 0) out += Need(Need.Kind.Proposals, if (open == 1) "A proposal is open in the group" else "$open proposals are open in the group", "The text appears when the group has decided.")
        return out
    }
}
