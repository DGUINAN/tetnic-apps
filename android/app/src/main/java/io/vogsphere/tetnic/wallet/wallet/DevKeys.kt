package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject

/**
 * One developer key as a tetnic's administration lists it (`/admin/devkey-rights`): stored on that tetnic, known to the chain,
 * or both. [sign] is a setting of that one tetnic; [memories] and [towels] are decided for the whole group and written on the chain.
 */
data class DevKey(val scope: String, val root: String, val fingerprint: String, val name: String, val stored: Boolean, val onChain: Boolean,
                  val anchor: Boolean, val sign: Boolean, val memories: Boolean, val towels: Boolean, val sinceEpoch: Long? = null, val by: String = "") {
    /** What tells two keys apart, also when they share the four bytes of a scope. */
    val id: String get() = "$scope:$root"
    val title: String get() = name.ifBlank { "Key $fingerprint" }
}

/** What a developer key may do. [groupWide]: decided for the whole group, on the chain; otherwise a setting of this tetnic alone. */
enum class DevRight(val wire: String, val title: String, val groupWide: Boolean) {
    Sign("sign", "Sign on this tetnic", false),
    Memories("memories", "Sign blockchain memories", true),
    Towels("towels", "Install towels", true)
}

object DevKeys {
    private fun one(o: JSONObject) = DevKey(o.optString("scope"), o.optString("rootKeySha256"), o.optString("fingerprint").ifBlank { o.optString("rootKeySha256").take(16) },
        if (o.isNull("name")) "" else o.optString("name"), o.optBoolean("stored"), o.optBoolean("onChain"), o.optBoolean("trustAnchor"),
        o.optBoolean("sign"), o.optBoolean("memories"), o.optBoolean("towels"),
        if (o.isNull("sinceEpoch")) null else o.optLong("sinceEpoch", -1).takeIf { it >= 0 }, if (o.isNull("by")) "" else o.optString("by"))

    /** The list: the keys this tetnic holds first, then the build's trust anchors, then the others the chain knows; by name within each. */
    fun parse(json: String): List<DevKey> = JSONObject(json).optJSONArray("keys").let { a ->
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map(::one).filter { it.scope.isNotBlank() && it.root.isNotBlank() } }
        .sortedWith(compareBy({ !it.stored }, { !it.anchor }, { it.title.lowercase() }, { it.id }))

    /** The answer to a change: the key as it is afterwards. */
    fun parseOne(json: String): DevKey = one(JSONObject(json))

    fun has(k: DevKey, r: DevRight): Boolean = when (r) { DevRight.Sign -> k.sign; DevRight.Memories -> k.memories; DevRight.Towels -> k.towels }

    /** Why this right of this key cannot be changed here, in the tetnic's own reasons; null when it can. */
    fun fixed(k: DevKey, r: DevRight): String? = when {
        r == DevRight.Sign && !k.stored -> "This tetnic does not hold the secret key, so it cannot sign with it."
        r == DevRight.Memories && k.anchor -> "A trust anchor of the build: it may always sign memories."
        r.groupWide && !k.onChain -> "The keychain of this key is not on the chain yet."
        else -> null
    }

    /** Letting a tetnic sign with a key takes the developer's password for that key, once; taking it away does not. */
    fun needsPassword(r: DevRight, on: Boolean): Boolean = r == DevRight.Sign && on

    fun change(k: DevKey, r: DevRight, on: Boolean, password: String? = null): JSONObject =
        JSONObject().put("scope", k.scope).put("rootKeySha256", k.root).put("right", r.wire).put("allowed", on).apply { if (needsPassword(r, on) && password != null) put("password", password) }

    /** Where the key is, in a few words. */
    fun whereWords(k: DevKey): String = listOfNotNull("stored here".takeIf { k.stored }, "on the chain".takeIf { k.onChain }, "trust anchor".takeIf { k.anchor }).joinToString(", ").ifBlank { "not on the chain yet" }

    /** What it may do, in a few words, for the list. */
    fun rightsWords(k: DevKey): String = listOfNotNull("signs here".takeIf { k.sign }, "memories".takeIf { k.memories }, "towels".takeIf { k.towels }).joinToString(", ").ifBlank { "nothing allowed" }

    /** A refusal in plain words: the tetnic's own sentence when it gave one, otherwise what the number means here. */
    fun refusal(status: Int?, says: String?): String = says?.trim()?.takeIf { it.isNotEmpty() }?.replaceFirstChar { it.uppercase() }?.let { if (it.endsWith(".")) it else "$it." } ?: when (status) {
        401 -> "This access key is not valid on this tetnic any more."
        403 -> "This access key may not change developer keys. It needs the admin role."
        404 -> "This tetnic does not have this page of developer keys yet."
        409 -> "This cannot be changed for this key."
        503 -> "This tetnic is not ready yet. Try again in a moment."
        504 -> "The group has not answered yet. Look again in a moment."
        null -> "This tetnic cannot be reached."
        else -> "This tetnic could not do that."
    }
}
