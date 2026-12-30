@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.wallet

import android.content.Context
import kotlinx.cinterop.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/**
 * A saved tetnic entry.
 * The token is encrypted at rest; the private key never leaves the phone.
 *
 * Data model room for later: admin-QR import and keychain verification.
 *
 * [isAnchor] marks a pre-seeded built-in anchor (Prax, 2026-12-15): token-free, shown in the chooser but
 * never saved to the store and never removable. App-side only — it is not persisted (TetnicStore's JSON keys
 * are unchanged) and is not a wire/root structure.
 */
data class TetnicEntry(
    val id: String,
    val url: String,
    val keychainRoot: String,
    val tokenLabel: String,
    val token: String,
    val isAnchor: Boolean = false,
    /** Earlier keys of this phone for the same tetnic: offered when the one in use is refused. */
    val others: List<String> = emptyList(),
)

/** The entry with another key in use; the one it had stays on the phone. Pure. */
fun TetnicEntry.using(key: String): TetnicEntry =
    copy(token = key, others = (others + token).filter { it.isNotBlank() && it != key }.distinct().takeLast(8))

/**
 * Persists the list of saved tetnic entries. Tokens are encrypted with a Secure Enclave key that does not
 * ask the person ([AccessKeySeal]) — iOS 2026-12-27, Prax, beside the Android file, which uses an AES-256 key
 * in the Android Keystore. The JSON keys on disk are the same as Android's; `token_iv` is empty on iOS,
 * because the ECIES envelope carries its own ephemeral point. Nothing in the Android folder changed.
 */
class TetnicStore(context: Context) {
    private val prefs = context.getSharedPreferences("tetnics", Context.MODE_PRIVATE)

    fun all(): List<TetnicEntry> {
        val raw = prefs.getString("list", null) ?: return emptyList()
        val a = JSONArray(raw)
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val enc = o.getString("token_enc")
            val iv = o.getString("token_iv")
            val token = decryptToken(enc, iv)
            TetnicEntry(
                id = o.getString("id"),
                url = o.getString("url"),
                keychainRoot = o.optString("keychain_root", ""),
                tokenLabel = o.getString("token_label"),
                token = token,
                others = o.optJSONArray("others")?.let { l -> (0 until l.length()).mapNotNull { n ->
                    runCatching { l.getJSONObject(n).let { decryptToken(it.getString("enc"), it.getString("iv")) } }.getOrNull() } }.orEmpty(),
            )
        }
    }

    fun add(entry: TetnicEntry) {
        val list = all().filterNot { it.id == entry.id } + entry
        save(list)
    }

    fun remove(id: String) {
        save(all().filterNot { it.id == id })
    }

    /** Set the access token of a saved entry (Claude, 2026-12-17: "Get an access key" fills it in). */
    fun setToken(id: String, token: String) {
        val list = all().toMutableList()
        val i = list.indexOfFirst { it.id == id }
        if (i >= 0) { list[i] = list[i].using(token); save(list) }
    }

    /** Rename a saved entry (Claude, 2026-12-17, point 5: the person can rename a tetnic). */
    fun rename(id: String, label: String) {
        val list = all().toMutableList()
        val i = list.indexOfFirst { it.id == id }
        if (i >= 0) { list[i] = list[i].copy(tokenLabel = label); save(list) }
    }

    fun lastUsedId(): String? = prefs.getString("last_used", null)

    fun setLastUsed(id: String) {
        prefs.edit().putString("last_used", id).apply()
    }

    /** What the person is called; it goes into the name of the access keys this phone asks for. */
    fun myName(): String = prefs.getString("my_name", "") ?: ""

    fun setMyName(name: String) { prefs.edit().putString("my_name", name.trim()).apply() }

    /** Whether the first-run welcome has been dismissed. */
    fun welcomeSeen(): Boolean = prefs.getBoolean("welcome_seen", false)

    fun setWelcomeSeen() {
        prefs.edit().putBoolean("welcome_seen", true).apply()
    }

    private fun save(list: List<TetnicEntry>) {
        val a = JSONArray()
        list.forEach { e ->
            val (enc, iv) = encryptToken(e.token)
            a.put(JSONObject()
                .put("id", e.id)
                .put("url", e.url)
                .put("keychain_root", e.keychainRoot)
                .put("token_label", e.tokenLabel)
                .put("token_enc", enc)
                .put("token_iv", iv)
                .put("others", JSONArray(e.others.map { t -> encryptToken(t).let { (x, v) -> JSONObject().put("enc", x).put("iv", v) } })))
        }
        prefs.edit().putString("list", a.toString()).apply()
    }

    // ---- token sealing via a Secure Enclave ECIES key that does not ask (AccessKeySeal) ----

    private fun encryptToken(token: String): Pair<String, String> =
        Base64.getEncoder().encodeToString(seal.seal(token.encodeToByteArray())) to ""

    /** "" only when the key is gone, as on Android. Any other fault is thrown: taken as "" it would be saved over the good token with the next change. */
    private fun decryptToken(enc: String, iv: String): String =
        seal.open(Base64.getDecoder().decode(enc))?.decodeToString() ?: ""

    companion object {
        private const val KEY_ALIAS = "tetnic-token-v1"
        private val seal = AccessKeySeal(KEY_ALIAS)
    }
}
