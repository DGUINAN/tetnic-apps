package io.vogsphere.tetnic.wallet.wallet

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import android.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * A saved tetnic entry.
 * The token is encrypted at rest via Android Keystore (AES-256-GCM). The private key never leaves the phone.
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
 * Persists the list of saved tetnic entries. Tokens are encrypted with an AES-256 key in the Android Keystore.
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

    // ---- token encryption via Android Keystore (AES-256-GCM) ----

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun encryptToken(token: String): Pair<String, String> {
        val ks = keyStore()
        val key = (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
            val gen = KeyGenerator.getInstance("AES", "AndroidKeyStore")
            val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            gen.init(spec)
            gen.generateKey()
        }
        // The Keystore generates the IV (measured on API 35, keystore2: a caller-provided IV on ENCRYPT is
        // refused, "Caller-provided IV not permitted"); read it back through cipher.iv. Decrypting with the
        // stored IV is accepted, so tokens stored earlier stay readable. Same fix as PhoneTokenStore.encrypt.
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv ?: throw IllegalStateException("the Keystore generated no IV")
        val enc = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(enc, Base64.NO_WRAP) to Base64.encodeToString(iv, Base64.NO_WRAP)
    }

    private fun decryptToken(enc: String, iv: String): String {
        val ks = keyStore()
        val key = ks.getKey(KEY_ALIAS, null) as? SecretKey ?: return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return String(cipher.doFinal(Base64.decode(enc, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    companion object {
        private const val KEY_ALIAS = "tetnic-token-v1"
    }
}
