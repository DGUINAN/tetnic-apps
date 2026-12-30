@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.wallet

import android.content.Context
import kotlinx.cinterop.*
import org.json.JSONObject

/**
 * The phone_token a claimed admin QR answer carries, stored PER TETNIC ADDRESS and encrypted at rest
 * (iOS port 2026-12-27, Prax). The token is a credential: never displayed, never written in clear.
 *
 * Android seals it with an AES-256-GCM Keystore key. iOS has no symmetric key in the keychain, so per
 * Claude we seal with [AccessKeySeal]: a P-256 Secure Enclave key over ECIES, when-unlocked, this device
 * only, no user presence — the token is read silently for the Bearer header, so it does NOT ask Face ID
 * each time (unlike the wallet words). The sealed bytes are at rest only and need not match Android.
 * The stored JSON keeps Android's keys; `token_iv` is empty, because the ECIES envelope carries its own.
 *
 * Same public surface as the Android PhoneTokenStore: store, get, loginKey, remove, addressKey.
 */
class PhoneTokenStore(context: Context) {
    private val prefs = context.getSharedPreferences("phone_tokens", Context.MODE_PRIVATE)

    fun store(address: String, phoneToken: String, loginKey: String) {
        val all = JSONObject(prefs.getString("tokens", null) ?: "{}")
        val enc = encrypt(phoneToken)
        all.put(addressKey(address), JSONObject().put("token_enc", enc).put("token_iv", "").put("login_key", loginKey))
        prefs.edit().putString("tokens", all.toString()).apply()
    }

    fun get(address: String): String? {
        val o = entry(address) ?: return null
        return runCatching { decrypt(o.getString("token_enc")) }.getOrNull()
    }

    fun loginKey(address: String): String? = entry(address)?.optString("login_key", SHARED_LOGIN_KEY)

    private fun entry(address: String): JSONObject? {
        val all = JSONObject(prefs.getString("tokens", null) ?: "{}")
        return all.optJSONObject(addressKey(address))
            ?: all.keys().asSequence().firstOrNull { io.vogsphere.tetnic.wallet.data.sameAddress(it, address) }?.let { all.optJSONObject(it) }
    }

    fun remove(address: String) {
        val all = JSONObject(prefs.getString("tokens", null) ?: "{}")
        all.remove(addressKey(address))
        prefs.edit().putString("tokens", all.toString()).apply()
    }

    // ---- token sealing: a Secure Enclave ECIES key that does not ask (AccessKeySeal) ----

    private val seal = AccessKeySeal(KEY_ALIAS)

    private fun encrypt(token: String): String =
        java.util.Base64.getEncoder().encodeToString(seal.seal(token.encodeToByteArray()))

    /** Null when the key is gone: opening never makes one, so a token sealed with a lost key stays closed. */
    private fun decrypt(enc: String): String? =
        seal.open(java.util.Base64.getDecoder().decode(enc))?.decodeToString()

    companion object {
        private const val KEY_ALIAS = "tetnic-phone-token-v1"
        fun addressKey(address: String): String = address.trim().trimEnd('/')
    }
}
