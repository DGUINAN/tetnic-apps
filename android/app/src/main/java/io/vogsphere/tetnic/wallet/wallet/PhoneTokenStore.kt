package io.vogsphere.tetnic.wallet.wallet

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/**
 * The phone_token a claimed admin QR answer carries (build 212: POST /auth/bootstrap answers with
 * `phone_id`, `phone_token`, `tetnic_id` — the tetnic), stored PER
 * TETNIC ADDRESS and encrypted at rest with an AES-256-GCM key in the Android Keystore. The Keystore
 * generates the IV on encrypt (measured on API 35: a caller-provided IV is refused), read back through
 * cipher.iv — decrypting with the stored IV is accepted. The approvals screen sends it as
 * `Authorization: Bearer <phone_token>` on
 * GET /auth/approvals/{id} (PhoneRoutes: "a paired phone token is required" without one). The token is
 * a credential: it is never displayed and never written in clear.
 */
class PhoneTokenStore(context: Context) {
    private val prefs = context.getSharedPreferences("phone_tokens", Context.MODE_PRIVATE)

    /** Store [phoneToken] for the tetnic at [address], with the sign-in key it was given for, replacing any stored before. */
    fun store(address: String, phoneToken: String, loginKey: String) {
        val all = JSONObject(prefs.getString("tokens", null) ?: "{}")
        val (enc, iv) = encrypt(phoneToken)
        all.put(addressKey(address), JSONObject().put("token_enc", enc).put("token_iv", iv).put("login_key", loginKey))
        prefs.edit().putString("tokens", all.toString()).apply()
    }

    /** The token stored for [address], or null when there is none. */
    fun get(address: String): String? {
        val o = entry(address) ?: return null
        return runCatching { decrypt(o.getString("token_enc"), o.getString("token_iv")) }.getOrNull()
    }

    /** The name of the sign-in key that the tetnic at [address] knows, or null when this phone is not paired with it. */
    fun loginKey(address: String): String? = entry(address)?.optString("login_key", SHARED_LOGIN_KEY)

    private fun entry(address: String): JSONObject? {
        val all = JSONObject(prefs.getString("tokens", null) ?: "{}")
        // The same tetnic written another way (letter case, a default port, a saved entry older than the code) is the
        // same tetnic: a key fetch from My tetnics must not fail on spelling.
        return all.optJSONObject(addressKey(address))
            ?: all.keys().asSequence().firstOrNull { io.vogsphere.tetnic.wallet.data.sameAddress(it, address) }?.let { all.optJSONObject(it) }
    }

    /** Drop the token stored for [address]. */
    fun remove(address: String) {
        val all = JSONObject(prefs.getString("tokens", null) ?: "{}")
        all.remove(addressKey(address))
        prefs.edit().putString("tokens", all.toString()).apply()
    }

    // ---- token encryption via Android Keystore (AES-256-GCM), same shape as TetnicStore ----

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun encrypt(token: String): Pair<String, String> {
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
        // Measured on the emulator (API 35, keystore2): a caller-provided IV on ENCRYPT is refused
        // ("Caller-provided IV not permitted"), so the Keystore generates the IV and we read it back
        // through cipher.iv; decrypting with the stored IV is accepted. (TetnicStore.encryptToken still
        // supplies its own IV and fails the same way on API 31+ — reported separately, not fixed here.)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv ?: throw IllegalStateException("the Keystore generated no IV")
        val enc = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(enc, Base64.NO_WRAP) to Base64.encodeToString(iv, Base64.NO_WRAP)
    }

    private fun decrypt(enc: String, iv: String): String {
        val ks = keyStore()
        val key = ks.getKey(KEY_ALIAS, null) as? SecretKey ?: throw IllegalStateException("the phone-token key is gone")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return String(cipher.doFinal(Base64.decode(enc, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    companion object {
        private const val KEY_ALIAS = "tetnic-phone-token-v1"

        /**
         * Tokens are keyed by the tetnic address, trimmed and without a trailing slash — the same
         * normalisation [Bootstrap.singleAddress] applies, so the key the bootstrap stored under and the
         * key the approvals screen looks up (the approve QR's base URL) agree.
         */
        fun addressKey(address: String): String = address.trim().trimEnd('/')
    }
}
