package io.vogsphere.tetnic.wallet.wallet

import android.content.Context
import android.security.keystore.KeyInfo
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyFactory
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.util.Base64

/**
 * The phone's ES256 login key (plan §3, 2026-12-06). Android Keystore EC P-256 (secp256r1, SHA256withECDSA),
 * StrongBox-backed when available, user-auth required per use, non-exportable. One key per paired tetnic.
 * The private key never leaves the phone.
 *
 * M-2 fault fix (2026-12-16): the key demanded an unlock for every signature, but no code ever asked for
 * the fingerprint, so every sign threw. [signatureForUnlock] + [signAfterUnlock] are the unlock path: the
 * Signature is handed to BiometricPrompt inside a CryptoObject (see ui/PhoneUnlock), and after the prompt
 * succeeds the signature is produced. And a phone with no StrongBox chip now falls back to the ordinary
 * AndroidKeyStore key instead of failing — the design (approvals-design-2026-12-06) says StrongBox
 * "when available".
 */
class LoginKey(private val context: Context, private val alias: String) {

    fun exists(): Boolean = keyStore().containsAlias(alias)

    /** Drop a key that no tetnic took. */
    fun forget() = keyStore().deleteEntry(alias)

    /** Load or create the ES256 key. StrongBox when the device supports it; user-auth per use. */
    fun loadOrCreate(): PrivateKey {
        val ks = keyStore()
        val existing = ks.getKey(alias, null) as? PrivateKey
        if (existing != null) {
            // Review point 2 (Claude, 2026-12-16), reworked: compare the key's rules through KeyInfo and
            // replace it only when the rules were READ and differ. When the rules cannot be read, KEEP the
            // key — one failed read must never delete an administrator's key (point 2b). Nobody has
            // enrolled with the old key, so nothing is lost by replacing a key whose rules are wrong.
            val info = keyInfo(existing)
            if (info == null) return existing
            // Point 2 (Claude, 2026-12-16): what could not be read never deletes a key. The auth type is
            // judged only on API 30+; where it is judged but cannot be read, KEEP the key rather than let an
            // unreadable read become 0 and count as "wrong rules".
            val type = runCatching { info.userAuthenticationType }.getOrNull()
            if (type == null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) return existing
            if (rulesAreCurrent(info.isUserAuthenticationRequired, info.userAuthenticationValidityDurationSeconds, type ?: 0, android.os.Build.VERSION.SDK_INT)) {
                return existing
            }
            ks.deleteEntry(alias)
        }
        return try {
            generateKey(strongBox = true)
        } catch (e: StrongBoxUnavailableException) {
            // M-2 fault fix (2026-12-16): no StrongBox chip on this phone. The fallback the design
            // intended ("setIsStrongBoxBacked(true) when available", approvals-design-2026-12-06):
            // the ordinary AndroidKeyStore key (TEE/SoC-backed), same algorithm, same user-auth rule.
            generateKey(strongBox = false)
        }
    }

    // The "are these the current rules?" decision lives in the pure top-level rulesAreCurrent(...) below
    // (review point 2c), so it is unit-tested without a device; loadOrCreate reads KeyInfo and calls it.

    /** The KeyInfo of an AndroidKeyStore key, or null when it is not one / cannot be read. */
    private fun keyInfo(key: PrivateKey): KeyInfo? = try {
        KeyFactory.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
            .getKeySpec(key, KeyInfo::class.java) as KeyInfo
    } catch (e: Exception) {
        null
    }

    private fun generateKey(strongBox: Boolean): PrivateKey {
        val gen = java.security.KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        val builder = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setAlgorithmParameterSpec(java.security.spec.ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setIsStrongBoxBacked(strongBox)
            .setInvalidatedByBiometricEnrollment(false)
            // Review point 1 (Claude, 2026-12-16): setUserAuthenticationRequired(true) for EVERY API
            // level. It is the flag that actually makes the key demand an unlock; setUserAuthentication-
            // Parameters only says HOW it may be unlocked and, per the KeyInfo reference, "has effect
            // only if user authentication is required". It used to stand only in the below-API-30 branch,
            // so on API 30+ the key signed with no unlock at all. Required for all; parameters added on
            // API 30+ where the device credential can be bound and the per-use timeout is controllable.
            .setUserAuthenticationRequired(true)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            // Review point A (Claude, 2026-12-16): the key must allow exactly what the unlock prompt
            // allows, or the device PIN cannot unlock it. API 30+ is the level where the device
            // credential can be bound to a key at all, and where setUserAuthenticationParameters
            // exists. Timeout 0 = authentication required for every use.
            builder.setUserAuthenticationParameters(
                0,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
            )
        }
        gen.initialize(builder.build())
        return gen.generateKeyPair().private
    }

    // Review point B (Claude, 2026-12-16): these return the PUBLIC KEY in SPKI DER, not the whole
    // certificate. The server reads an SPKI key (X509EncodedKeySpec in PhoneApprovals.verify), so
    // sending certificate.encoded made every signature be refused. certificate.publicKey.encoded
    // is the SPKI form of the same key.

    /** Public key in SPKI DER bytes (hex). */
    fun publicKeyHex(): String {
        val pub = keyStore().getCertificate(alias) as? X509Certificate ?: return ""
        return pub.publicKey.encoded.joinToString("") { "%02x".format(it) }
    }

    /** Public key in SPKI DER bytes, base64. */
    fun publicKeySpkiB64(): String {
        val pub = keyStore().getCertificate(alias) as? X509Certificate ?: return ""
        return Base64.getEncoder().encodeToString(pub.publicKey.encoded)
    }

    /** Sign [bytes] with the ES256 key. Returns DER-encoded ECDSA signature, base64. */
    fun sign(bytes: ByteArray): String {
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(loadOrCreate())
        sig.update(bytes)
        return Base64.getEncoder().encodeToString(sig.sign())
    }

    /**
     * A SHA256withECDSA Signature bound to the login key, for the CryptoObject unlock flow (M-2 fix,
     * 2026-12-16). The key requires user authentication per use; hand this Signature to BiometricPrompt
     * inside a CryptoObject, and only after the prompt succeeds call [signAfterUnlock].
     */
    fun signatureForUnlock(): Signature {
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(loadOrCreate())
        return sig
    }

    /** Sign [bytes] with an unlock Signature whose user authentication already succeeded. DER, base64. */
    fun signAfterUnlock(sig: Signature, bytes: ByteArray): String {
        sig.update(bytes)
        return Base64.getEncoder().encodeToString(sig.sign())
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
}

/** The one key that all pairings shared until app 35. Pairings from then go on with it until their code is scanned again. */
const val SHARED_LOGIN_KEY = "tetnic-bootstrap-v1"

/**
 * The key for a pairing with the addresses of one code, given the key each address has now (null: not paired).
 * Every pairing has a key of its own (security list 2026-12-25, point 3): with one key for all, a dishonest tetnic
 * could show a sign-in of ANOTHER tetnic as its own, and the phone's signature was good there. The key hangs on the
 * address and not on the tetnic's id, because an id is public and anybody can claim it.
 */
fun loginKeyFor(now: List<String?>, fresh: () -> String): String {
    val one = now.distinct().singleOrNull()
    return if (one == null || one == SHARED_LOGIN_KEY) fresh() else one
}

/**
 * Review point 2 (Claude, 2026-12-16), reworked — the "were these made with the rules this build asks
 * for?" decision as a small PURE function of (required, seconds, type, apiLevel), so it is unit-tested
 * without a device (point 2c). It uses only inlined compile-time constants, so it runs on the JVM.
 *
 *  - [required] is KeyInfo.isUserAuthenticationRequired: the key must demand an unlock (point 1).
 *  - [seconds] is KeyInfo.getUserAuthenticationValidityDurationSeconds. Only a value ABOVE 0 means "not
 *    per use" (point 2a): a per-use key reports 0 on API 30+ (setUserAuthenticationParameters(0, …)) and
 *    -1 below API 30 (setUserAuthenticationRequired(true) alone). The old check was != 0, which is true
 *    for -1, so every loadOrCreate below Android 11 deleted the key and made a new one — the phone was
 *    never stably enrolled. Test for > 0, so both 0 and -1 count as per-use.
 *  - [type] is KeyInfo.getUserAuthenticationType, compared to BIOMETRIC_STRONG|DEVICE_CREDENTIAL on API 30+
 *    only: the device credential cannot be bound to a Keystore key below API 30, so the type is not checked
 *    there (and a below-11 key reports a type that would not match anyway).
 */
fun rulesAreCurrent(required: Boolean, seconds: Int, type: Int, apiLevel: Int): Boolean {
    if (!required) return false
    if (seconds > 0) return false
    if (apiLevel >= android.os.Build.VERSION_CODES.R) {
        val want = KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
        if (type and want != want) return false
    }
    return true
}
